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
        repeat(8){assertNull(frame(it*90,human.copy(score=.4f),mid.copy(kind="unknown")))}
    }
    @Test fun neverCombineDifferentTracks(){
        val left=mid.copy(l=.25f,r=.38f)
        val right=mid.copy(l=.62f,r=.75f)
        assertNull(frame(0,left));assertNull(frame(90,left));assertNull(frame(180,right))
    }

    @Test fun allClasses(){
        for(kind in targets.keys+"steps"){
            g.reset()
            val b=mid.copy(kind=kind)
            assertNull(frame(0,b));assertNull(frame(100,b));assertEquals(b,frame(200,b))
        }
    }
    @Test fun flatFloor(){assertNull(Steps.find(IntArray(64*112){129}))}
    @Test fun oneEdge(){assertNull(Steps.find(IntArray(64*112){if(it/64>60)210 else 10}))}
    @Test fun repeatedEdges(){
        val candidate=Steps.find(IntArray(64*112){if((it/64)%12<6)180 else 40})
        assertEquals("steps",candidate?.kind)
    }
    @Test fun narrowStripes(){assertNull(Steps.find(IntArray(64*112){if(it%64<20 && (it/64)%12<6)180 else 40}))}

    @Test fun vehicleOccludesSteps(){
        val stairs=Box("steps",.2f,.5f,.8f,.9f)
        for(vehicle in listOf("car","truck","bus")){
            val v=Box(vehicle,.2f,.1f,.85f,.8f)
            assertEquals(listOf(v),Steps.merge(listOf(v),stairs))
        }
    }
    @Test fun separateStepsAreKept(){
        val v=Box("bus",.1f,.1f,.9f,.59f)
        val stairs=Box("steps",.2f,.5f,.8f,.9f)
        assertEquals(listOf(v,stairs),Steps.merge(listOf(v),stairs))
    }
}
