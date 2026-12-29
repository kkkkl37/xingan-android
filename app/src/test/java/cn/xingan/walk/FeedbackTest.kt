package cn.xingan.walk

import org.junit.Assert.*
import org.junit.Test

class FeedbackTest {
    @Test fun combinedUsesOneOrdinaryPulseAndBanner(){
        var calls=0
        val out=Feedback.foreground(Feedback.BOTH){calls++;true}
        assertEquals(1,calls)
        assertTrue(out.banner)
        assertEquals(Feedback.Result.REQUESTED,out.result)
    }
    @Test fun vibrationOnlyRequestsExactlyOnce(){
        var calls=0
        val out=Feedback.foreground(Feedback.VIBRATION){calls++;true}
        assertEquals(1,calls)
        assertFalse(out.banner)
        assertEquals(Feedback.Result.REQUESTED,out.result)
    }
    @Test fun textNeverRequestsVibration(){
        assertEquals(Feedback.Output(true,Feedback.Result.TEXT_ONLY),
            Feedback.foreground(Feedback.TEXT){error("unexpected motor call")})
    }
    @Test fun motorFailureKeepsText(){
        for(mode in listOf(Feedback.BOTH,Feedback.VIBRATION))
            assertEquals(Feedback.Output(true,Feedback.Result.FAILED),Feedback.foreground(mode){false})
    }
    @Test fun systemNotificationHasOneOwner(){
        var posts=0
        val outcome=Feedback.background(false,true,{posts++;true},{error("duplicate pulse")})
        assertEquals(1,posts)
        assertEquals(Feedback.Result.CHANNEL,outcome)
    }
    @Test fun overlayPostsOneVibratingNotification(){
        var posts=0
        val outcome=Feedback.background(true,true,{posts++;true},{error("no second pulse")})
        assertEquals(1,posts)
        assertEquals(Feedback.Result.OVERLAY_CHANNEL,outcome)
    }
    @Test fun noReportedMotorStillUsesTheNotificationService(){
        val result=Feedback.background(true,true,{true},{false})
        assertEquals(Feedback.Result.OVERLAY_CHANNEL,result)
    }
    @Test fun failedOverlayPostTriesOneDirectPulse(){
        val attempts=mutableListOf<String>()
        val result=Feedback.background(true,true,{attempts.add("post");false},{attempts.add("direct");true})
        assertEquals(listOf("post","direct"),attempts)
        assertEquals(Feedback.Result.REQUESTED,result)
    }
    @Test fun mutedChannelAppliesToBothVisualRoutes(){
        for(overlay in listOf(false,true)){
            var posts=0
            val outcome=Feedback.background(overlay,false,{posts++;true},{error("channel muted")})
            assertEquals(if(overlay)0 else 1,posts)
            assertEquals(Feedback.Result.MUTED,outcome)
        }
    }
    @Test fun errorsAreNotReportedAsSuccess(){
        assertEquals(Feedback.Result.POST_FAILED,Feedback.background(false,true,{false},{error("no pulse")}))
        assertEquals(Feedback.Result.FAILED,Feedback.background(true,true,{false},{false}))
    }
}
