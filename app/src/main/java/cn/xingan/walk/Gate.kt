package cn.xingan.walk

import kotlin.math.max
import kotlin.math.min

data class Box(val kind:String, val l:Float, val t:Float, val r:Float, val b:Float, val score:Float=1f) {
    val inLane get() = (l+r)/2 in .25f.. .75f && b in .4f..1f
    val name get() = if(kind=="steps") "疑似台阶" else targets[kind]?:"其他"
    fun iou(o:Box):Float {
        val inter = max(0f,min(r,o.r)-max(l,o.l))*max(0f,min(b,o.b)-max(t,o.t))
        return inter / max(.00001f,(r-l)*(b-t)+(o.r-o.l)*(o.b-o.t)-inter)
    }
}

/** One-to-one association in normalized, upright preview coordinates. */
class Gate {
    private class Track(var box:Box, var seen:Long) {
        val history=ArrayDeque<Pair<Long,Boolean>>()
        var lastAlert = -10000L
    }
    private val tracks=mutableListOf<Track>()
    private var previous = -1L
    fun reset(){ tracks.clear(); previous = -1L }
    fun step(time:Long, input:List<Box>,single:Boolean=false):Box? {
        if(time<=previous) return null
        previous=time
        val boxes=input.filter{it.score>=.5f && (it.kind in targets || it.kind=="steps")}
        tracks.removeAll{time-it.seen>800}
        val assigned=mutableMapOf<Track,Int>()
        val links=tracks.flatMap { tr -> boxes.mapIndexedNotNull { i,b ->
            val overlap=tr.box.iou(b)
            if(tr.box.kind==b.kind && overlap>=.3f) Triple(tr,i,overlap) else null
        }}.sortedByDescending{it.third}
        for((tr,i,_) in links) if(tr !in assigned && i !in assigned.values) assigned[tr]=i
        for(i in boxes.indices) if(i !in assigned.values){
            val tr=Track(boxes[i],time)
            tracks.add(tr); assigned[tr]=i
        }
        var alert:Box?=null
        for(tr in tracks) {
            val box=assigned[tr]?.let{boxes[it]}
            if(box!=null){ tr.seen=time; tr.box=box }
            val hit=box?.inLane==true
            val h=tr.history
            h.addLast(time to hit)
            while(h.size>5 || time-h.first().first>800) h.removeFirst()
            if(hit && (single || h.count{it.second}>=3) && time-tr.lastAlert>=5000) {
                tr.lastAlert=time
                if(alert==null) alert=box
            }
        }
        return alert
    }
}
