package cn.xingan.walk

import kotlin.math.abs
import kotlin.math.max

val targets=linkedMapOf(
    "person" to "行人", "bicycle" to "自行车", "car" to "汽车", "motorcycle" to "摩托车",
    "bus" to "公交车", "truck" to "卡车", "dog" to "狗", "cat" to "猫",
    "potted plant" to "盆栽", "vase" to "花瓶", "chair" to "椅凳", "bench" to "长椅", "suitcase" to "行李箱", "fire hydrant" to "消防栓"
)

val extras=mapOf("unknown obstacle" to "疑似障碍","unknown seat" to "疑似障碍",
    "steps" to "疑似台阶","landing" to "疑似楼梯末端","wall" to "疑似墙面",
    "door" to "疑似门","curb" to "疑似路缘","bucket" to "疑似水桶","seat" to "疑似椅凳")

fun threshold(kind:String)=when(kind){
    "potted plant","vase"->.31f
    "chair","bench","unknown seat"->.39f
    "seat"->.23f
    else->.50f
}

// A geometric candidate only, not an extra category trained into EfficientDet.
// Look for broad edges with the same direction and approximately regular spacing.
object Steps {
    const val W=64
    const val H=112
    // Broad vehicles and close-up pots can produce repetitive edges. Only suppress
    // the geometric cue, never a detected vehicle or a nearby smaller object.
    private val vehicles=setOf("bus","truck","car")
    fun merge(objects:List<Box>,candidate:Box?):List<Box>{
        if(candidate==null)return objects
        val area=(candidate.r-candidate.l)*(candidate.b-candidate.t)
        val occluded=objects.any { v->
            if(v.kind !in vehicles && v.family!="container")false else {
                val w=(minOf(candidate.r,v.r)-maxOf(candidate.l,v.l)).coerceAtLeast(0f)
                val h=(minOf(candidate.b,v.b)-maxOf(candidate.t,v.t)).coerceAtLeast(0f)
                w*h>=area*(if(v.family=="container").32f else .50f)
            }
        }
        return if(occluded)objects else objects+candidate
    }
    fun find(y:IntArray):Box? {
        require(y.size==W*H)
        var best=0
        var result:Box?=null
        val score=IntArray(H)
        // A second pass admits faint risers on polished stone, but requires
        // stronger horizontal support and more regular spacing.
        for(limit in intArrayOf(10,4)) {
            for(tilt in -8..8 step 2){
                for(row in 24..106){
                    var up=0; var down=0;var left=0;var right=0
                    for(x in 14..49) {
                        val i=(row+((x-32)*tilt)/44)*W+x
                        val diff=y[i+W]-y[i-W]
                        if(diff>limit)up++ else if(diff< -limit) down++
                        if(abs(diff)>limit){if(x<25)left++ else if(x>38)right++}
                    }
                    score[row]=if(left<3||right<3||minOf(up,down)>6)0 else if(up>=down) up else -down
                }
                for(sign in intArrayOf(-1,1)){
                    val peaks=(25..105).filter{val v=sign*score[it];v>=(if(limit==10)21 else 26) && v>sign*score[it-1] && v>=sign*score[it+1]}
                    for(i in peaks.indices) for(j in i+1 until peaks.size){
                        val step=peaks[j]-peaks[i]
                        if(step !in 4..21)continue
                        var last=peaks[j];var n=2;var strength=abs(score[last])+abs(score[peaks[i]])
                        for(k in j+1 until peaks.size){
                            val gap=peaks[k]-last
                            if(abs(gap-step)>(if(limit==10)max(2,step/3) else max(1,step/4)) || gap<4)continue
                            last=peaks[k];strength+=abs(score[last]);n++
                        }
                        if(n>=4 && last>=62 && last-peaks[i]>=15 && strength>best){
                            best=strength
                            result=Box("steps",.21875f,(peaks[i]-2f)/H,.78125f,(last+2f)/H)
                        }
                    }
                }
            }
            if(result!=null)break
        }
        return result
    }
}
