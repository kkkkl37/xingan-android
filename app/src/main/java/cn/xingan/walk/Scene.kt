package cn.xingan.walk

import android.view.View
import android.content.Context
import android.graphics.*

val ink=Color.parseColor("#132F30")
val pine=Color.parseColor("#006653")
val mint=Color.parseColor("#CFF3D7")
val sand=Color.parseColor("#F6F6EF")
val orange=Color.parseColor("#FFB94C")

class Scene(c:Context):View(c) {
    var camera=false
    var demo=false
    var boxes=listOf<Box>()
    var guide=true
    var shift=0f
    var stairDemo=false
    var photoRatio=0f
    private val pen=Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c:Canvas){
        val d=resources.displayMetrics.density
        var w=width.toFloat();var h=height.toFloat()
        if(photoRatio>0){
            w=minOf(w,h*photoRatio); h=w/photoRatio
            c.translate((width-w)/2,(height-h)/2)
        }
        fun color(v:Int){ pen.style=Paint.Style.FILL;pen.color=v }
        fun rect(x:Float,y:Float,a:Float,b:Float,v:Int){color(v);c.drawRect(x,y,a,b,pen)}
        fun dot(x:Float,y:Float,r:Float,v:Int){color(v);c.drawCircle(x,y,r,pen)}
        fun line(x:Float,y:Float,a:Float,b:Float,v:Int,s:Float){
            color(v);pen.strokeWidth=s;pen.strokeCap=Paint.Cap.ROUND;c.drawLine(x,y,a,b,pen)
        }
        fun poly(v:Int,vararg xy:Float){
            val path=Path();path.moveTo(xy[0],xy[1]); for(i in 2 until xy.size step 2)path.lineTo(xy[i],xy[i+1])
            path.close();color(v);c.drawPath(path,pen)
        }
        if(!camera) {
            c.drawColor(0xffd6eee9.toInt())
            c.save()
            val z=minOf(w/340f,h/255f)
            c.translate(w/2,h*.55f);c.scale(z,z)
            val leaf=0xff388675.toInt();val light=0xff91c59a.toInt();val moss=0xffb5d690.toInt()
            val cream=0xfffff8dc.toInt();val road=0xfff1dcc0.toInt()
            dot(59f,-58f,34f,0xffffbf52.toInt())
            for (i in listOf(-88f,100f,14f)){
                line(i-13,-70+i/5,i+12,-70+i/5,cream,6f);dot(i,-74+i/5,6f,cream)
            }
            rect(-220f,0f,220f,500f,light)
            for(i in -2..2){
                val x=i*51f
                val y=if (i==0)-48f else -31f
                rect(x-24,y,x+24,4f,cream)
                rect(x-26,y-4,x+26,y,0xffcd8658.toInt())
                for(j in -1..1) for(k in 0..1)rect(x+j*13-3,y+6+k*12,x+j*13+3,y+14+k*12,leaf)
            }
            poly(0xffcd8658.toInt(),-29f,-51f,0f,-65f,29f,-51f)
            dot(0f,-53f,5f,cream)
            rect(-6f,-12f,6f,4f,ink)
            for(sign in listOf(-1f,1f)){
                c.save();c.scale(sign,1f)
                for(i in 0..6) {
                    val x=38+i*26f;val y=7+i*5f;val radius=12+i*4f
                    line(x,y,x,y-radius*2.8f,pine,radius*.19f)
                    dot(x,y-radius*2.6f,radius,if(i%2==0)leaf else pine)
                    dot(x-radius*.4f,y-radius*3,radius*.7f,if(i%2==0)light else leaf)
                    dot(x+13,y,12+i*1f,if(i%2==0)moss else light)
                }
                c.restore()
            }
            poly(road,-20f,3f,20f,3f,550f,400f,-550f,400f)
            for(s in listOf(-1f,1f)){
                line(s*20,4f,s*360,258f,cream,3f)
                val a=88f*s
                line(a,40f,a,-25f,ink,3f);line(a,-25f,a-9*s,-25f,ink,3f);dot(a-9*s,-20f,4f,cream)
            }
            for(i in 0..3) line(-13f-i*6f,12f+i*i*9,13f+i*6f,12f+i*i*9,0xffdfc6ac.toInt(),1f)
            c.save();c.translate(-25f,38f);c.scale(.78f,.78f)
            color(0x28132f30);c.drawOval(-22f,48f,30f,55f,pen)
            line(0f,0f,14f,22f,ink,9f);line(14f,22f,24f,44f,ink,7f)
            line(1f,1f,-5f,28f,pine,9f);line(-5f,28f,-17f,47f,pine,7f)
            line(-18f,48f,-10f,48f,ink,5f);line(24f,45f,32f,45f,ink,5f)
            dot(6f,-44f,10f,0xffcf8352.toInt());dot(2f,-49f,10f,ink)
            line(5f,-29f,-15f,-14f,orange,8f);line(-15f,-14f,-21f,-6f,orange,7f)
            line(5f,-30f,0f,-2f,orange,21f)
            line(-5f,-28f,-8f,-12f,pine,14f)
            line(6f,-26f,18f,-12f,0xffda6b39.toInt(),8f);line(18f,-12f,30f,-23f,0xffda6b39.toInt(),6f)
            c.restore()
            c.restore()
            if(demo && stairDemo){
                if(shift>0f){
                    val n=((1f-shift)*8).toInt()+1
                    for(i in 0 until n){
                        val y=h*(.84f-.057f*i)
                        val pad=w*(.19f+.017f*i)
                        rect(pad,y-h*.055f,w-pad,y,0xffadbdb8.toInt())
                        rect(pad,y-h*.055f,w-pad,y-h*.039f,0xfff3f6f1.toInt())
                    }
                }
            }else{
            val bx=if(demo)shift*w else w*.78f
            c.save();c.translate(bx,h*.78f);c.scale(z,z)
            for(x in listOf(-23f,23f)){
                color(ink);pen.style=Paint.Style.STROKE;pen.strokeWidth=3f;c.drawCircle(x,0f,14f,pen)
            }
            val frame=0xffd65b32.toInt()
            line(-23f,0f,0f,0f,frame,3f);line(0f,0f,-8f,-23f,frame,3f);line(-23f,0f,-6f,-16f,frame,3f)
            line(-6f,-16f,15f,-16f,frame,3f);line(0f,0f,15f,-16f,frame,3f);line(23f,0f,12f,-29f,ink,3f)
            line(11f,-29f,19f,-29f,ink,3f);line(-13f,-24f,-4f,-24f,ink,4f);dot(0f,0f,3f,ink)
            c.restore()
            }
        }
        if((camera||demo)&&guide){
            for(zone in Zone.values()){
                val x=w*zone.edge;val y=h*zone.top
                val tint=when(zone){
                    Zone.OUTER->0xff82d9ff.toInt()
                    Zone.MIDDLE->0xffffdc76.toInt()
                    Zone.INNER->0xff8bf1cb.toInt()
                }
                if(zone==Zone.INNER){color(0x1725d99d);c.drawRect(x,y,w-x,h,pen)}
                pen.style=Paint.Style.STROKE
                pen.pathEffect=DashPathEffect(floatArrayOf(7*d,5*d),0f)
                pen.strokeWidth=2.8f*d;pen.color=0x70000000
                c.drawRect(x,y,w-x,h-1.5f*d,pen)
                pen.strokeWidth=1.5f*d;pen.color=tint
                c.drawRect(x,y,w-x,h-1.5f*d,pen)
                pen.pathEffect=null
            }
            val labels=mutableListOf<RectF>()
            for(b in boxes){
                if(demo && !b.inLane)continue
                val col=if(b.inLane)orange else if(!b.relevant)0xffd6e8ff.toInt() else mint
                pen.style=Paint.Style.STROKE;pen.strokeWidth=2*d;pen.color=col
                c.drawRoundRect(b.l*w,b.t*h,b.r*w,b.b*h,5*d,5*d,pen)
                val txt=when{
                    demo && stairDemo->"模拟楼梯"
                    demo->"模拟自行车"
                    b.regional->b.name+" · 区域推测"
                    b.kind in extras->b.name+" · 实验"
                    else->b.name+" "+(100*b.score).toInt()+"%"
                }
                pen.textSize=(if(photoRatio>0) 10 else 12)*d
                val tw=pen.measureText(txt)+12*d
                val l=(b.l*w).coerceAtMost(w-tw).coerceAtLeast(0f)
                val first=(b.t*h-23*d).coerceAtLeast(0f)
                val t=(listOf(first)+(1..12).flatMap{listOf(first-it*25*d,first+it*25*d)})
                    .firstOrNull { y -> y>=0 && y+22*d<=h && labels.none{
                        it.intersects(l-d,y-d,l+tw+d,y+23*d)
                    }} ?: continue
                labels.add(RectF(l,t,l+tw,t+22*d))
                color(col);c.drawRoundRect(l,t,l+tw,t+22*d,5*d,5*d,pen)
                color(ink);c.drawText(txt,l+6*d,t+16*d,pen)
                dot((b.l+b.r)/2*w,b.b*h,4*d,col)
            }
        }
    }
}
