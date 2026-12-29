package cn.xingan.walk

import kotlin.math.max
import kotlin.math.min

enum class Zone(val edge:Float,val top:Float,val title:String) {
    OUTER(.04f,.14f,"外框"), MIDDLE(.145f,.27f,"中框"), INNER(.25f,.4f,"内框");
    fun contains(x:Float,y:Float)=x in edge..(1f-edge) && y in top..1f
}

data class Box(val kind:String, val l:Float, val t:Float, val r:Float, val b:Float, val score:Float=1f,val regional:Boolean=false) {
    val zone get()=when(kind){
        "person","bicycle","car","motorcycle","bus","truck","dog","cat","unknown obstacle",
        "horse","cow","sheep","train","skateboard","sports ball","scooter","tricycle"->Zone.OUTER
        "wall","door","parking meter","wheelchair","cart","fence","turnstile","kiosk","ladder","refrigerator","cabinet"->Zone.MIDDLE
        else->Zone.INNER
    }
    val relevant get()=Campus.canWarn(this)
    val inLane get()=relevant && zone.contains((l+r)*.5f,b)
    val name get()=if(regional && kind in targets)"疑似"+targets[kind] else targets[kind]?:extras[kind]?:"其他"
    val message get()=if(kind=="steps") "疑似楼梯起点" else name
    val family get()=when(kind){
        "chair","bench","seat","unknown seat"->"seat"
        "cat","unknown obstacle"->"cat"
        "car","bus","truck"->"vehicle"
        "bag","suitcase","backpack","handbag"->"bag"
        "cart","wheelchair"->"wheels"
        "motorcycle","scooter"->"motorcycle"
        "bucket","vase","potted plant","bin","box","waste","barrel"->"container"
        "wall","door"->"facade"
        else->kind
    }
    val accepted get()=r>l && b>t && (kind in targets || kind in extras) && score>=(if(regional).34f else threshold(kind))
    fun iou(o:Box):Float {
        val inter = max(0f,min(r,o.r)-max(l,o.l))*max(0f,min(b,o.b)-max(t,o.t))
        return inter / max(.00001f,(r-l)*(b-t)+(o.r-o.l)*(o.b-o.t)-inter)
    }
}

// Track a whole flight separately. Losing the camera or one frame must never
// turn into a "last stair" cue. No assertion of direction or safe passage.
private class Flight {
    var active=false
    var near=false
    var began=0L
    var lastSeen=0L
    var lastEntry=-10000L
    var validGap=0L
    var misses=0
    var closeViews=0
    var evidence=0
    var prior= -1L
    var motionAt= -10000L
    var pulses=0
    var sensor=false
    var pendingEnd=false
    fun motion(t:Long,magnitude:Float){
        sensor=true
        if(active && magnitude>11.2f && t-motionAt>=310){motionAt=t;pulses++}
    }
    fun pause(){
        misses=0;validGap=0;prior= -1;evidence=0;pendingEnd=false
        if(active){near=false;closeViews=0;pulses=0}
    }
    fun observe(t:Long,stairs:Box?,blocked:Boolean,canNotify:Boolean):Box? {
        val dt=t-prior
        if(prior<0 || dt>800){misses=0;validGap=0;evidence=0;pendingEnd=false;near=false;closeViews=0}
        prior=t
        if(active && t-lastSeen>12000){active=false;pendingEnd=false}
        if(stairs!=null){
            misses=0;validGap=0;pendingEnd=false
            if(!active){
                if(stairs.kind!="steps")return null
                if(!stairs.inLane){evidence=0;return null}
                if(++evidence<3 || !canNotify || t-lastEntry<5000)return null
                active=true;began=t;lastEntry=t;lastSeen=t
                closeViews=0;near=false;pulses=0
                return stairs
            }
            lastSeen=t
            if(stairs.b>=.69f && ++closeViews>=3)near=true
            return null
        }
        evidence=0
        if(!active)return null
        if(blocked){misses=0;validGap=0;pendingEnd=false;near=false;closeViews=0;return null}
        if(misses++>0 && dt in 1..800)validGap+=dt
        if(misses>=5 && validGap>=1300 && near && lastSeen-began>=1600 &&
            (!sensor || (pulses>=2 && t-motionAt<3600)))pendingEnd=true
        if(pendingEnd && canNotify){
            active=false;pendingEnd=false
            return Box("landing",.25f,.65f,.75f,1f)
        }
        if(validGap>=4000 && !pendingEnd)active=false
        return null
    }
}

class Gate {
    private class Track(var box:Box, var seen:Long) {
        val history=ArrayDeque<Pair<Long,Boolean>>()
        var lastAlert = -10000L
    }
    private val tracks=mutableListOf<Track>()
    private var previous = -1L
    private var flight=Flight()
    val onStairs get()=flight.active
    fun motion(time:Long,magnitude:Float)=flight.motion(time,magnitude)
    fun reset(){ tracks.clear(); previous = -1L;flight=Flight() }
    fun pause(){tracks.forEach{it.history.clear()};flight.pause()}
    fun step(time:Long, input:List<Box>,single:Boolean=false,canNotify:Boolean=true):Box? {
        if(time<=previous)return null
        previous=time
        val valid=input.filter{it.accepted}
        val risks=valid.filter{it.relevant}
        // The last one or two risers no longer form a complete staircase.
        // Continue the same flight without ever starting one from a curb.
        val edgeRemains=flight.active && valid.any{it.kind=="curb" && it.inLane}
        val stairs=valid.firstOrNull{it.kind=="steps"} ?: if(edgeRemains)valid.first{it.kind=="curb"} else null
        val blocked=valid.any{it.kind!="steps" && it.r-it.l>.42f && it.b>.65f &&
            (it.inLane || Campus.obscures(it))}
        val cue=flight.observe(time,stairs,blocked,canNotify)
        val boxes=risks.filter{it.kind!="steps" && it.kind!="landing" &&
            !(flight.active && (it.kind=="curb" || it.family=="facade"))}
        // A missed detection clears evidence after 800 ms but retains the
        // last announced identity until the five-second cooldown expires.
        tracks.removeAll{time-it.seen>800 && time-it.lastAlert>=5000}
        val assigned=mutableMapOf<Track,Int>()
        val used=mutableSetOf<Int>()
        val links=tracks.flatMap { tr -> boxes.mapIndexedNotNull { i,b ->
            val overlap=tr.box.iou(b)
            val fresh=time-tr.seen<=800
            if(tr.box.family==b.family && overlap>=(if(fresh).25f else .35f))
                Triple(tr,i,overlap+if(fresh)1f else 0f) else null
        }}.sortedByDescending{it.third}
        for((tr,i,_) in links) if(tr !in assigned && used.add(i)) assigned[tr]=i
        for(i in boxes.indices) if(i !in used){
            val tr=Track(boxes[i],time)
            tracks.add(tr); assigned[tr]=i
        }
        var alert:Box?=cue
        // A recent person or vehicle must not wait behind a static object.
        for(tr in tracks.sortedBy{it.box.zone.ordinal}) {
            val box=assigned[tr]?.let{boxes[it]}
            if(box!=null){tr.seen=time;tr.box=box}
            val hit=box?.inLane==true
            val h=tr.history
            h.addLast(time to hit)
            while(h.size>5 || time-h.first().first>800)h.removeFirst()
            if(!hit || alert!=null || !canNotify || time-tr.lastAlert<5000)continue
            val minimum=when {
                single -> 1
                box.regional && (box.kind in Campus.additions || box.zone==Zone.OUTER) -> 3
                box.zone==Zone.OUTER -> if(box.score>=.65f)1 else 2
                box.zone==Zone.MIDDLE -> 2
                else -> 3
            }
            if(h.count{it.second}>=minimum){tr.lastAlert=time;alert=box}
        }
        return alert
    }
}

internal fun acceleration(v:FloatArray)=kotlin.math.sqrt(v[0]*v[0]+v[1]*v[1]+v[2]*v[2])
