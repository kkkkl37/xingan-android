package cn.xingan.walk

import org.junit.Assert.*
import org.junit.Test

class FeedbackTest {
    @Test fun combinedUsesOneOrdinaryPulseAndBanner(){
        val calls=mutableListOf<Boolean>()
        val out=Feedback.foreground(Feedback.BOTH,false){calls.add(it)}
        assertEquals(listOf(false),calls)
        assertTrue(out.banner)
        assertEquals(Feedback.Result.ORDINARY_REQUEST,out.result)
    }
    @Test fun choiceSurvivesCombinedAndMotorOnly(){
        for(useNotification in listOf(true,false)){
            val calls=mutableListOf<Boolean>()
            for(mode in listOf(Feedback.BOTH,Feedback.VIBRATION)){
                val out=Feedback.foreground(mode,useNotification){calls.add(it)}
                assertEquals(mode==Feedback.BOTH,out.banner)
            }
            assertEquals(listOf(useNotification,useNotification),calls)
        }
    }
    @Test fun textNeverRequestsVibration(){
        assertEquals(Feedback.Output(true,Feedback.Result.TEXT_ONLY),
            Feedback.foreground(Feedback.TEXT,true){error("unexpected motor call")})
    }
    @Test fun motorFailureKeepsText(){
        for(mode in listOf(Feedback.BOTH,Feedback.VIBRATION))
            assertEquals(Feedback.Output(true,Feedback.Result.FAILED),Feedback.foreground(mode,false){false})
    }
    @Test fun systemNotificationHasOneOwner(){
        var posts=0
        val outcome=Feedback.background(false,true,{posts++;true},{error("duplicate pulse")})
        assertEquals(1,posts)
        assertEquals(Feedback.Result.CHANNEL,outcome)
    }
    @Test fun overlayMakesOneRequest(){
        var pulses=0
        val outcome=Feedback.background(true,true,{error("duplicate notification")},{pulses++;true})
        assertEquals(1,pulses)
        assertEquals(Feedback.Result.NOTIFICATION_REQUEST,outcome)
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
        assertEquals(Feedback.Result.FAILED,Feedback.background(true,true,{error("no post")},{false}))
    }
}
