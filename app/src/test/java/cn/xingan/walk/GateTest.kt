package cn.xingan.walk

import org.junit.Assert.*
import org.junit.Test

class GateTest {
    private val mid=Box("suitcase",.3f,.3f,.7f,.9f)
    private val side=Box("suitcase",.02f,.3f,.22f,.8f)
    private val human=mid.copy(kind="chair")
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
        repeat(8){assertNull(frame(it*90,human.copy(kind="person",score=.4f),mid.copy(kind="unknown")))}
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
            assertEquals(kind,if(b.relevant)1 else 0,(0..3).count{frame(it*100,b)!=null})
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

    private val stairs=mid.copy(kind="steps")
    @Test fun earlyWarning(){
        for(kind in listOf("person","car","truck","bus","motorcycle","bicycle","cat","dog")){
            g.reset()
            val b=side.copy(kind=kind)
            assertEquals(b,frame(0,b))
            assertEquals(Zone.OUTER,b.zone)
        }
    }
    @Test fun weakMovableNeedsTwoFrames(){
        val b=side.copy(kind="person",score=.55f)
        assertNull(frame(0,b));assertEquals(b,frame(100,b))
    }
    @Test fun middleBand(){
        for(kind in listOf("wall","door")){
            g.reset()
            val edge=side.copy(kind=kind)
            val middle=edge.copy(l=.16f,r=.22f)
            assertFalse(edge.inLane);assertTrue(middle.inLane)
            assertFalse(middle.copy(kind="bucket").inLane)
            assertNull(frame(0,edge));assertNull(frame(100,middle));assertEquals(middle,frame(200,middle))
        }
    }
    @Test fun noDuplicateAfterDropoutAndLabelJitter(){
        val a=mid.copy(kind="bus")
        assertEquals(a,frame(0,a))
        assertNull(frame(900))
        val b=a.copy(kind="truck",l=.31f)
        assertNull(frame(2600,b));g.pause()
        assertNull(frame(4999,b));assertEquals(b,frame(5000,b))
    }
    @Test fun independentPeople(){
        val a=side.copy(kind="person");val b=a.copy(l=.71f,r=.9f)
        assertEquals(a,frame(0,a,b));assertEquals(b,frame(100,a,b))
        assertNull(frame(200,b,a))
    }
    @Test fun silentFrameMustNotConsumeCooldown(){
        val b=mid.copy(kind="car")
        assertNull(g.step(0,listOf(b),canNotify=false))
        assertEquals(b,g.step(100,listOf(b)))
    }
    @Test fun oneFlightTwoEvents(){
        val events=(0..170).mapNotNull{i->
            if(i<145 && i !in 87..92)frame(i*100,stairs) else frame(i*100)
        }
        assertEquals(listOf("steps","landing"),events.map{it.kind})
    }
    @Test fun noEndFromPauseOrCameraGap(){
        repeat(45){frame(it*100,stairs)}
        g.pause()
        repeat(40){assertNull(frame(6500+it*100))}
    }
    @Test fun stationaryCameraNoEnd(){
        g.motion(0,9.8f)
        repeat(48){frame(it*100,stairs)}
        repeat(35){assertNull(frame(4800+it*100))}
    }
    @Test fun motionAndClearFramesConfirmEnd(){
        g.motion(0,9.8f)
        repeat(48){g.motion(it*100L,if(it%6==0)12f else 9.8f);frame(it*100,stairs)}
        assertEquals(listOf("landing"),(48..78).mapNotNull{frame(it*100)?.kind})
    }
    @Test fun otherDangerStillWarnsDuringFlight(){
        repeat(30){frame(it*100,stairs)}
        val person=mid.copy(kind="person")
        assertEquals(person,frame(3000,stairs,person))
        assertNull(frame(3100,stairs,person))
    }
    @Test fun blockedStepsNotAnExit(){
        repeat(45){frame(it*100,stairs)}
        val obstruction=mid.copy(kind="person",l=.05f,r=.95f)
        repeat(30){assertNotEquals("landing",frame(4500+it*100,obstruction)?.kind)}
    }
    @Test fun lowContrastStone(){
        val gray=IntArray(64*112){if((it/64)%14<7)128 else 121}
        assertEquals("steps",Steps.find(gray)?.kind)
    }
    @Test fun curbVersusSingleLine(){
        assertNull(Structure.curb(IntArray(64*112){if(it/64>67)129 else 80}))
        assertEquals("curb",Structure.curb(IntArray(64*112){if(it/64 in 69..75)129 else 80})?.kind)
    }
    @Test fun framedDoorAndWall(){
        assertEquals("door",Structure.facade(IntArray(64*112){if(it%64 in 16..47 && it/64 in 14..94)123 else 70})?.kind)
        assertEquals("wall",Structure.facade(IntArray(64*112){if(it/64<85)175 else 70})?.kind)
        assertNull(Structure.facade(IntArray(64*112){155}))
    }
    @Test fun railingVersusSeat(){
        val rail=Box("bench",.02f,.3f,.98f,.42f)
        assertTrue(Structure.rail(rail,IntArray(64*112),false))
        assertFalse(Structure.rail(human,IntArray(64*112),false))
    }

    @Test fun containerTextureIsNotAStaircase(){
        val vase=Box("vase",.22f,.4f,.64f,.93f,.68f)
        assertEquals(listOf(vase),Steps.merge(listOf(vase),stairs))
    }
    @Test fun lastRiserHoldsFlight(){
        repeat(45){frame(it*100,stairs)}
        val curb=Box("curb",.18f,.7f,.82f,.83f)
        repeat(20){assertNull(frame(4500+it*100,curb))}
        assertEquals(listOf("landing"),(65..90).mapNotNull{frame(it*100)?.kind})
    }
}
