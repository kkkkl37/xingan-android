package cn.xingan.walk

import org.junit.Assert.*
import org.junit.Test

class GateTest {
    private val mid=Box("bicycle",.3f,.3f,.7f,.9f)
    private val side=Box("bicycle",.02f,.3f,.22f,.8f)
    private val human=mid.copy(kind="person")
    private val g=Gate()
    private fun frame(t:Int,vararg b:Box)=g.step(t.toLong(),b.toList())
    @Test fun roadside(){ repeat(20){ assertNull(frame(it*100,side)) } }
    @Test fun briefPass(){repeat(2){assertNull(frame(it*100,mid))};repeat(10){assertNull(frame(200+it*100))}}
    @Test fun threeOfFive(){
        assertNull(frame(0,mid)); assertNull(frame(100)); assertNull(frame(200,mid))
        assertNull(frame(300)); assertEquals(mid,frame(400,mid))
    }
    @Test fun expiry(){assertNull(frame(0,mid));assertNull(frame(700,mid));assertNull(frame(900,mid))}
    @Test fun separateClasses(){
        assertNull(frame(0,mid));assertNull(frame(100,mid));assertNull(frame(200,human))
        assertNull(frame(300,human));assertEquals(human,frame(400,human))
    }
    @Test fun cooldown(){
        val alerts=(0..60).filter{frame(it*100,mid)!=null}
        assertEquals(listOf(2,52),alerts)
    }
    @Test fun reset(){frame(0,mid);frame(100,mid);g.reset();assertNull(frame(200,mid))}
    @Test fun baseline(){assertEquals(mid,g.step(0,listOf(mid),true))}
    @Test fun ignoreWeakAndUnknown(){
        repeat(8){assertNull(frame(it*90,human.copy(score=.4f),mid.copy(kind="car")))}
    }
    @Test fun neverCombineDifferentTracks(){
        val left=mid.copy(l=.25f,r=.38f)
        val right=mid.copy(l=.62f,r=.75f)
        assertNull(frame(0,left));assertNull(frame(90,left));assertNull(frame(180,right))
    }
}
