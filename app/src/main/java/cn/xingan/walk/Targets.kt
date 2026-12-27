package cn.xingan.walk

import kotlin.math.abs
import kotlin.math.max

val targets=linkedMapOf(
    "person" to "行人", "bicycle" to "自行车", "car" to "汽车", "motorcycle" to "摩托车",
    "bus" to "公交车", "truck" to "卡车", "dog" to "狗", "cat" to "猫",
    "chair" to "椅子", "bench" to "长椅", "suitcase" to "行李箱", "fire hydrant" to "消防栓"
)

// A geometric candidate only, not an extra category trained into EfficientDet.
// Look for broad edges with the same direction and approximately regular spacing.
object Steps {
    const val W=64
    const val H=112
    // Broad vehicle surfaces can produce repetitive edges. Only suppress
    // the geometric cue, never a detected vehicle or a nearby smaller object.
    private val vehicles=setOf("bus","truck","car")
    fun merge(objects:List<Box>,candidate:Box?):List<Box>{
        if(candidate==null)return objects
        val area=(candidate.r-candidate.l)*(candidate.b-candidate.t)
        val occluded=objects.any { v->
            if(v.kind !in vehicles)false else {
                val w=(minOf(candidate.r,v.r)-maxOf(candidate.l,v.l)).coerceAtLeast(0f)
                val h=(minOf(candidate.b,v.b)-maxOf(candidate.t,v.t)).coerceAtLeast(0f)
                w*h>=area*.50f
            }
        }
        return if(occluded)objects else objects+candidate
    }
    fun find(y:IntArray):Box? {
        require(y.size==W*H)
        var best=0
        var result:Box?=null
        val score=IntArray(H)
        for(tilt in -6..6 step 2){
            for(row in 24..106){
                var up=0; var down=0;var left=0;var right=0
                for(x in 14..49) {
                    val i=(row+((x-32)*tilt)/44)*W+x
                    val diff=y[i+W]-y[i-W]
                    if(diff>10)up++ else if(diff< -10) down++
                    if(abs(diff)>10){if(x<25)left++ else if(x>38)right++}
                }
                score[row]=if(left<3||right<3)0 else if(up>=down) up else -down
            }
            for(sign in intArrayOf(-1,1)){
                val peaks=(25..105).filter{val v=sign*score[it];v>=21 && v>sign*score[it-1] && v>=sign*score[it+1]}
                for(i in peaks.indices) for(j in i+1 until peaks.size){
                    val step=peaks[j]-peaks[i]
                    if(step !in 4..21)continue
                    var last=peaks[j];var n=2;var strength=abs(score[last])+abs(score[peaks[i]])
                    for(k in j+1 until peaks.size){
                        val gap=peaks[k]-last
                        if(abs(gap-step)>max(2,step/3) || gap<4)continue
                        last=peaks[k];strength+=abs(score[last]);n++
                    }
                    if(n>=4 && last>=62 && last-peaks[i]>=15 && strength>best){
                        best=strength
                        result=Box("steps",.21875f,(peaks[i]-2f)/H,.78125f,(last+2f)/H)
                    }
                }
            }
        }
        return result
    }
}
