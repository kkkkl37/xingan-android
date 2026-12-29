package cn.xingan.walk

import kotlin.math.abs
import kotlin.math.roundToInt

/** Semantic checks belong to the proposed object, not the whole scene. */
object Review {
    private val cats=setOf("tabby","tiger cat","Persian cat","Siamese cat","Egyptian cat")
    private val seats=setOf("folding chair","rocking chair","barber chair","park bench")
    fun railScore(p:List<Pair<String,Float>>)=p.filter{it.first=="bannister" || it.first=="banister"}.sumOf{it.second.toDouble()}.toFloat()
    fun seatScore(p:List<Pair<String,Float>>)=p.filter{it.first in seats}.sumOf{it.second.toDouble()}.toFloat()

    fun review(b:Box,local:List<Pair<String,Float>>,diagonal:Boolean,stairs:Boolean,sceneRail:Boolean):Box? {
        if(b.family!="seat" && b.kind!="cat")return b
        val positive=maxOf(seatScore(local),Campus.custom(local,"seat")*.8f)
        val rail=railScore(local)
        val feline=maxOf(local.filter{it.first in cats}.sumOf{it.second.toDouble()}.toFloat(),
            Campus.custom(local,"cat").takeIf{it>=.66f}?:0f)
        if(feline<.16f && positive<.2f && Campus.conflict(local))return null
        if(b.kind=="cat" && feline>=.16f && feline>positive && feline>rail)return b
        if(rail>=.1f && rail>positive || (diagonal && positive<.5f))return null
        if(b.kind=="cat"){
            if(positive>=.23f && positive>feline)return b.copy(kind="seat",score=positive.coerceAtMost(1f))
            // Unknown does not mean safe. Keep the outer-zone warning but
            // never announce a cat solely on the detector's guess.
            return b.copy(kind="unknown obstacle")
        }
        val edge=(b.l+b.r)/2 !in .23f.. .77f
        if(positive<.22f && (stairs || sceneRail || (edge && b.score<.56f)))return null
        if(positive<.15f && b.score<.53f)return b.copy(kind="unknown seat")
        return b
    }

    // Search the crop rather than the central image. Score both edge signs and
    // tolerate short gaps along a handrail. A second parallel edge and regular
    // upright posts provide evidence even when no stair pattern is detected.
    fun handrail(b:Box,g:IntArray):Boolean {
        val l=(b.l*64).toInt().coerceIn(1,62)
        val r=(b.r*64).toInt().coerceIn(1,62)
        val top=(b.t*112).toInt().coerceIn(2,109)
        val base=(b.b*112).toInt().coerceIn(2,109)
        if(r-l<9 || base-top<7)return false
        var posts=0;var last= -10
        for(x in l..r){
            val vertical=(top..base).count{y->abs(g[y*64+x+1]-g[y*64+x-1])>=16}
            if(vertical*100>=(base-top+1)*48 && x-last>=3){posts++;last=x}
        }
        val n=r-l+1
        val scores=IntArray(112)
        for(delta in -(base-top)..(base-top)){
            if(abs(delta)<5 && posts<4)continue
            val start=top+maxOf(0,-delta)
            val end=base-maxOf(0,delta)
            val offsets=IntArray(n){(delta*it.toFloat()/(n-1)).roundToInt()}
            for(y in start..end){
                var pos=0;var neg=0
                for(i in 0 until n){
                    val idx=(y+offsets[i])*64+l+i
                    val d=g[idx+64]-g[idx-64]
                    if(d>16)pos++ else if(d< -16)neg++
                }
                val hit=if(pos>neg)pos else -neg
                scores[y]=hit
                if(abs(hit)*100 < n*60)continue
                if(posts>=4 && abs(hit)*100>=n*74)return true
                if(abs(delta)<(base-top)*.30f)continue
                for(k in maxOf(start,y-7)..y-2){
                    if(hit*scores[k]<0 && abs(scores[k])*100>=n*62)return true
                }
            }
        }
        return false
    }
}
