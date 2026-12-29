package cn.xingan.walk

import kotlin.math.abs
import kotlin.math.max

val targets=linkedMapOf(
    "person" to "行人", "bicycle" to "自行车", "car" to "汽车", "motorcycle" to "摩托车",
    "bus" to "公交车", "truck" to "卡车", "dog" to "狗", "cat" to "猫",
    "potted plant" to "盆栽", "vase" to "花瓶", "chair" to "椅凳", "bench" to "长椅", "suitcase" to "行李箱", "fire hydrant" to "消防栓",
    "airplane" to "飞机", "train" to "列车", "boat" to "船", "traffic light" to "信号灯",
    "stop sign" to "停车标志", "parking meter" to "停车计费柱", "bird" to "鸟",
    "horse" to "马", "sheep" to "羊", "cow" to "牛", "elephant" to "象",
    "bear" to "熊", "zebra" to "斑马", "giraffe" to "长颈鹿",
    "backpack" to "背包", "umbrella" to "雨伞", "handbag" to "手提包", "tie" to "领带",
    "frisbee" to "飞盘", "skis" to "滑雪板", "snowboard" to "单板滑雪板",
    "sports ball" to "球类", "kite" to "风筝", "baseball bat" to "棒球棒",
    "baseball glove" to "棒球手套", "skateboard" to "滑板", "surfboard" to "冲浪板", "tennis racket" to "网球拍",
    "bottle" to "瓶子", "wine glass" to "高脚杯", "cup" to "杯子", "fork" to "叉子",
    "knife" to "餐刀", "spoon" to "勺子", "bowl" to "碗", "banana" to "香蕉",
    "apple" to "苹果", "sandwich" to "三明治", "orange" to "橙子", "broccoli" to "西兰花",
    "carrot" to "胡萝卜", "hot dog" to "热狗", "pizza" to "披萨", "donut" to "甜甜圈", "cake" to "蛋糕",
    "couch" to "沙发", "bed" to "床", "dining table" to "桌子", "toilet" to "坐便器",
    "tv" to "电视或显示器", "laptop" to "笔记本电脑", "mouse" to "鼠标", "remote" to "遥控器",
    "keyboard" to "键盘", "cell phone" to "手机", "microwave" to "微波炉", "oven" to "烤箱",
    "toaster" to "烤面包机", "sink" to "水槽", "refrigerator" to "冰箱",
    "book" to "书本", "clock" to "钟表", "scissors" to "剪刀", "teddy bear" to "玩偶",
    "hair drier" to "吹风机", "toothbrush" to "牙刷"
)

val extras=mapOf("unknown obstacle" to "疑似障碍","unknown seat" to "疑似障碍",
    "steps" to "疑似台阶","landing" to "疑似楼梯末端","wall" to "疑似墙面",
    "door" to "疑似门","curb" to "疑似路缘","bucket" to "疑似水桶","seat" to "疑似椅凳",
    "bin" to "疑似箱桶", "waste" to "疑似垃圾桶", "cart" to "疑似推车", "wheelchair" to "疑似轮椅",
    "ladder" to "疑似梯子", "box" to "疑似箱子", "tree" to "疑似树木", "fence" to "疑似围栏",
    "barrel" to "疑似大桶", "turnstile" to "疑似闸机", "kiosk" to "疑似售货机",
    "shelves" to "疑似置物架", "blind" to "疑似窗户或百叶窗", "screen" to "疑似屏幕",
    "handset" to "疑似手机或平板", "bag" to "疑似箱包", "cover" to "疑似井盖",
    "scooter" to "疑似轻便摩托", "tricycle" to "疑似三轮车", "sign" to "疑似路牌",
    "rail" to "疑似扶手", "basket" to "疑似篮筐", "cabinet" to "疑似柜子")

fun threshold(kind:String)=when(kind){
    "potted plant","vase"->.31f
    "chair","bench","unknown seat"->.39f
    "seat"->.23f
    "airplane","boat","surfboard","skis","snowboard","horse","cow","sheep","bear","elephant","zebra","giraffe"->.72f
    "stop sign","traffic light"->.63f
    "cell phone","laptop","tv","keyboard","book"->.40f
    "backpack","handbag","umbrella","sports ball","bottle","skateboard"->.42f
    "dining table","couch","bed","parking meter"->.46f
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
    fun find(y:IntArray):Box? = scan(y,false)
    // Only used with strong semantic evidence. A tilted view may show
    // three partial risers, but a single straight stripe is never enough.
    fun oblique(y:IntArray):Box? = scan(y,true)
    private fun scan(y:IntArray,assisted:Boolean):Box? {
        require(y.size==W*H)
        var best=0
        var result:Box?=null
        val score=IntArray(H)
        // A second pass admits faint risers on polished stone, but requires
        // stronger horizontal support and more regular spacing.
        val tiltMax=if(assisted)32 else 8
        val rows=if(assisted)24..96 else 24..106
        for(limit in (if(assisted) intArrayOf(7) else intArrayOf(10,4))) {
            for(tilt in -tiltMax..tiltMax step 2){
                for(row in rows){
                    var up=0; var down=0;var left=0;var right=0
                    for(x in 14..49) {
                        val i=(row+((x-32)*tilt)/44)*W+x
                        val diff=y[i+W]-y[i-W]
                        if(diff>limit)up++ else if(diff< -limit) down++
                        if(abs(diff)>limit){if(x<25)left++ else if(x>38)right++}
                    }
                    score[row]=if(left<3||right<3||minOf(up,down)>(if(assisted)10 else 6))0 else if(up>=down) up else -down
                }
                for(sign in intArrayOf(-1,1)){
                    val peaks=(25 until rows.last).filter{val v=sign*score[it];v>=(if(assisted)15 else if(limit==10)21 else 26) && v>sign*score[it-1] && v>=sign*score[it+1]}
                    for(i in peaks.indices) for(j in i+1 until peaks.size){
                        val step=peaks[j]-peaks[i]
                        if(step !in 4..21)continue
                        var last=peaks[j];var n=2;var strength=abs(score[last])+abs(score[peaks[i]])
                        for(k in j+1 until peaks.size){
                            val gap=peaks[k]-last
                            if(abs(gap-step)>(if(limit==10 || assisted)max(2,step/3) else max(1,step/4)) || gap<4)continue
                            last=peaks[k];strength+=abs(score[last]);n++
                        }
                        if(n>=(if(assisted)3 else 4) && last>=(if(assisted)54 else 62) && last-peaks[i]>=(if(assisted)10 else 15) && strength>best){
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
