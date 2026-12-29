package cn.xingan.walk

import org.junit.Assert.*
import org.junit.Test

class CampusTest {
    private val center=Box("steps",.22f,.32f,.78f,.9f)
    private val phone=Box("cell phone",.24f,.25f,.76f,.85f,.88f)

    @Test fun completeDetectorVocabulary(){
        assertEquals(80,targets.size)
        assertEquals(80,targets.values.distinct().size)
    }
    @Test fun informationDoesNotBuzz(){
        for(k in listOf("cell phone","book","laptop","tv","traffic light","stop sign","keyboard","cover","shelves","rail","blind")){
            val g=Gate()
            val b=center.copy(kind=k)
            assertTrue(b.accepted)
            assertFalse(b.inLane)
            repeat(10){assertNull(g.step(it*100L,listOf(b)))}
        }
    }
    @Test fun repeatedLinesInsideObject(){
        for(k in listOf("cell phone","book","laptop","tv","keyboard","train","oven","dining table")){
            val b=phone.copy(kind=k)
            assertEquals(listOf(b),Campus.merge(listOf(b),center))
        }
    }
    @Test fun smallPhoneNotOccludingStairs(){
        assertTrue(Campus.merge(listOf(phone.copy(l=.01f,r=.2f)),center).contains(center))
    }
    @Test fun textureConflict(){
        for(k in listOf("walk/handset","walk/screen","walk/blind","walk/shelves","computer keyboard",
            "window shade","bookcase","television","monitor","web site","cellular telephone")){
            assertFalse(k,Campus.validSteps(listOf(k to .76f),true))
        }
        assertFalse(Campus.validSteps(listOf("walk/other" to .88f),false))
        assertTrue(Campus.validSteps(listOf("walk/stairs" to .69f),false))
        assertTrue(Campus.validSteps(listOf("bannister" to .44f),true))
    }
    @Test fun noStairsFromClassAlone(){
        assertNull(Campus.regional(center,listOf("walk/stairs" to .98f)))
    }
    @Test fun noStairExitFromScreen(){
        val g=Gate()
        repeat(46){g.step(it*100L,listOf(center))}
        repeat(21){assertNull(g.step(4600L+it*100,listOf(phone)))}
    }
    @Test fun agreementForStool(){
        val chair=Review.review(center.copy(kind="cat"),listOf("walk/seat" to .92f),false,false,false)
        assertEquals("seat",chair?.kind)
    }
    @Test fun carriedBagOnlyInPhoto(){
        val bag=center.copy(kind="backpack",l=.38f,r=.58f,b=.72f)
        val p=center.copy(kind="person")
        assertEquals(listOf(p),Campus.tidy(listOf(bag,p),false))
        assertTrue(Campus.tidy(listOf(bag,p),true).contains(bag))
        assertFalse(bag.copy(b=.6f).inLane)
        assertTrue(bag.inLane)
    }
    @Test fun regionalNeverFiresSingleFrame(){
        for(k in listOf("cart","wheelchair","waste","box","ladder")){
            val b=Campus.regional(center,listOf("walk/$k" to .94f))!!
            val g=Gate()
            assertTrue(b.regional);assertTrue(b.inLane)
            assertNull(g.step(0,listOf(b)));assertNull(g.step(110,listOf(b)))
            assertEquals(b,g.step(220,listOf(b)))
            assertNull(g.step(330,listOf(b)))
        }
        assertNull(Campus.regional(center,listOf("walk/waste" to .58f)))
    }
    @Test fun obliqueScanIsBounded(){
        val strong=listOf("walk/stairs" to .96f)
        val flat=IntArray(64*112){98}
        assertNull(Campus.stairCue(flat,null,strong,strong))
        val sloped=IntArray(64*112){i->if((i/64+i%64/2)%16<8)180 else 90}
        assertNotNull(Campus.stairCue(sloped,null,strong,strong))
        assertNull(Campus.stairCue(sloped,null,strong,listOf("walk/screen" to .94f)))
    }
    @Test fun noFalseAnimalOrLooseWarning(){
        assertFalse(center.copy(kind="cow",score=.58f).accepted)
        assertFalse(center.copy(kind="box",regional=true,score=.4f).inLane)
    }
    @Test fun uncertainContainersShareOneCooldown(){
        val mix=listOf("walk/waste" to .54f,"walk/box" to .20f)
        val b=Campus.regional(center,mix)!!
        assertEquals("bin",b.kind)
        assertEquals("疑似箱桶",b.name)
        val g=Gate()
        assertEquals(b,g.step(0,listOf(b),true))
        assertNull(g.step(300,listOf(b.copy(kind="waste")),true))
    }
    @Test fun retainSpecificEvidence(){
        val plant=listOf("pot" to .9f,"walk/plant" to .89f)
        assertFalse(Campus.weakContainer(plant))
        assertEquals("potted plant",Campus.regional(center,plant)?.kind)
        val bucket=listOf("walk/waste" to .73f,"bucket" to .75f)
        assertFalse(Campus.weakContainer(bucket))
        assertEquals("bucket",Campus.regional(center,bucket)?.kind)
    }
    @Test fun movingPriority(){
        val g=Gate()
        val table=center.copy(kind="dining table")
        val bike=center.copy(kind="bicycle")
        g.step(0,listOf(table));g.step(100,listOf(table))
        assertEquals(bike,g.step(200,listOf(table,bike)))
    }
}
