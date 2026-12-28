package cn.xingan.walk

import kotlin.math.abs

/** Experimental image-space cues, not distance or clearance estimates. */
object Structure {
    private const val W=Steps.W
    private fun IntArray.y(x:Int,r:Int)=this[r*W+x]

    // Search for the two long boundaries of a low raised strip; a lone line,
    // narrow texture or a whole staircase does not qualify.
    fun curb(g:IntArray):Box? {
        for(s in intArrayOf(0,3,-3,6,-6,10,-10)){
            val edges=mutableListOf<Int>()
            for(r in 58..102){
                var pos=0;var neg=0
                for(x in 10..53){
                    val row=r+(x-32)*s/44
                    val d=g.y(x,row+1)-g.y(x,row-1)
                    if(d>16)pos++ else if(d< -16)neg++
                }
                if(maxOf(pos,neg)>=34 && (edges.isEmpty() || r-abs(edges.last())>2))
                    edges+=if(pos>neg)r else -r
            }
            if(edges.size!=2 || edges[0]*edges[1]>=0)continue
            val top=abs(edges[0]);val bottom=abs(edges[1])
            if(bottom-top in 3..10)return Box("curb",.16f,(top-2)/112f,.84f,(bottom+2)/112f)
        }
        return null
    }

    // A framed door needs tall parallel jambs and a connecting lintel.
    // A plain wall requires a visible wall-floor junction and quiet surface.
    fun facade(g:IntArray):Box? {
        fun vertical(x:Int)=(24..83).count{abs(g.y(x-1,it)-g.y(x+1,it))>17}
        val l=(5..25).maxBy{vertical(it)}
        val r=(39..58).maxBy{vertical(it)}
        if(r-l in 15..48 && vertical(l)>=48 && vertical(r)>=48){
            val top=(6..28).firstOrNull{j->
                (l..r).count{abs(g.y(it,j+1)-g.y(it,j-1))>=15}*4 >= (r-l)*3
            }
            if(top!=null){
                val base=(84..108).lastOrNull{j->
                    abs(g.y(l-1,j)-g.y(l+1,j))>12 && abs(g.y(r-1,j)-g.y(r+1,j))>12
                }?:84
                return Box("door",l/64f,top/112f,r/64f,base/112f)
            }
        }
        for(row in 98 downTo 57){
            var up=0;var down=0;var flat=0
            for(x in 5..58){
                val d=g.y(x,row+1)-g.y(x,row-1)
                if(d>19)up++ else if(d< -19)down++
                for(y in row-38..row-5 step 3){
                    if(abs(g.y(x+1,y)-g.y(x-1,y))<6 && abs(g.y(x,y+1)-g.y(x,y-1))<6)flat++
                }
            }
            if(maxOf(up,down)>=49 && flat>=610)return Box("wall",.08f,.15f,.92f,row/112f)
        }
        return null
    }

    fun rail(b:Box,g:IntArray,stairs:Boolean):Boolean {
        if(b.family!="seat")return false
        val w=b.r-b.l;val h=b.b-b.t
        if(w>h*3.6f || (stairs && (w<h*.24f || (b.l+b.r)*.5f !in .22f.. .78f)))return true
        val left=(b.l*64).toInt().coerceIn(1,61)
        val right=(b.r*64).toInt().coerceIn(2,62)
        val top=(b.t*112).toInt().coerceIn(2,108)
        val bottom=(b.b*112).toInt().coerceIn(3,109)
        if(right-left<10 || bottom-top<8)return false
        // A strong diagonal traversing almost the entire proposed seat.
        for(s in intArrayOf(-10,-7,-5,-3,3,5,7,10))for(row in top..bottom){
            var pos=0;var neg=0
            for(x in left..right){
                val y=row+(x-left)*s/10
                if(y !in top..bottom)continue
                val d=g.y(x,y+1)-g.y(x,y-1)
                if(d>21)pos++ else if(d< -21)neg++
            }
            if(maxOf(pos,neg)*100 >= (right-left+1)*(if(stairs)67 else 83))return true
        }
        return false
    }
}
