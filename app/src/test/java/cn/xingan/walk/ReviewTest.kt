package cn.xingan.walk

import org.junit.Assert.*
import org.junit.Test

class ReviewTest {
    val chair=Box("chair",.24f,.16f,.76f,.81f,.75f)
    val cat=chair.copy(kind="cat",score=.82f)
    @Test fun catRequiresLocalEvidence(){
        val unknown=Review.review(cat,listOf("table" to .65f),false,false,false)!!
        assertEquals("疑似障碍",unknown.name)
        assertEquals(Zone.OUTER,unknown.zone)
        assertEquals(unknown,Gate().step(0,listOf(unknown)))
    }
    @Test fun trueCat(){
        val check=listOf("Egyptian cat" to .12f,"tabby" to .11f,"tiger cat" to .09f)
        assertEquals(cat,Review.review(cat,check,false,false,false))
    }
    @Test fun stoolWinsOverCat(){
        val box=Review.review(cat,listOf("folding chair" to .38f,"tabby" to .02f),false,false,false)!!
        assertEquals("seat",box.kind)
        assertTrue(box.accepted)
        assertEquals(Zone.INNER,box.zone)
    }
    @Test fun railingHasPriorityOverSeatGuess(){
        assertNull(Review.review(chair,listOf("bannister" to .28f),false,false,false))
        assertNull(Review.review(chair,emptyList(),true,false,false))
        assertNull(Review.review(chair,emptyList(),false,true,false))
        assertNull(Review.review(chair,emptyList(),false,false,true))
    }
    @Test fun strongSeatOnStaircase(){
        assertEquals(chair,Review.review(chair,listOf("folding chair" to .8f),false,true,true))
    }
    @Test fun preserveStairs(){
        val s=chair.copy(kind="steps")
        assertEquals(s,Review.review(s,listOf("bannister" to .92f),true,true,true))
    }
    @Test fun diagonalRail(){
        val g=IntArray(64*112){
            val x=it%64;val y=it/64
            if(y-x in 13..16)190 else 80
        }
        assertTrue(Review.handrail(chair,g))
        assertFalse(Review.handrail(chair,IntArray(g.size){127}))
    }
    @Test fun repeatedPostsAndRail(){
        val g=IntArray(64*112){
            val x=it%64;val y=it/64
            if(y in 24..26 || (y>26 && x%6==0))190 else 80
        }
        assertTrue(Review.handrail(chair,g))
    }
    @Test fun avoidNewWarningWhenLabelChanges(){
        val g=Gate()
        assertEquals(cat,g.step(0,listOf(cat)))
        val b=cat.copy(kind="unknown obstacle")
        assertNull(g.step(220,listOf(b)))
        assertNull(g.step(4400,listOf(cat)))
    }
    @Test fun channelHasExactlyOneOnInterval(){
        assertEquals(500L,Pulse.DURATION_MS)
        assertArrayEquals(longArrayOf(0L,Pulse.DURATION_MS),Pulse.channelTiming)
    }
    @Test fun channelTimingCannotBeMutatedByTheCaller(){
        val timing=Pulse.channelTiming
        timing[1]=0
        assertEquals(Pulse.DURATION_MS,Pulse.channelTiming[1])
    }
}
