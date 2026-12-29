package cn.xingan.walk

/** A visual notification with a vibrating channel already owns the pulse. */
object Feedback {
    const val BOTH=0
    const val TEXT=1
    const val VIBRATION=2
    const val FRONT_NOTIFICATION="frontNotification51"

    enum class Result {
        TEXT_ONLY, ORDINARY_REQUEST, NOTIFICATION_REQUEST, CHANNEL, MUTED, FAILED, POST_FAILED
    }
    data class Output(val banner:Boolean,val result:Result)

    fun foreground(mode:Int,useNotification:Boolean,request:(Boolean)->Boolean):Output {
        if(mode==TEXT)return Output(true,Result.TEXT_ONLY)
        val sent=request(useNotification)
        val result=when {
            !sent -> Result.FAILED
            useNotification -> Result.NOTIFICATION_REQUEST
            else -> Result.ORDINARY_REQUEST
        }
        return Output(mode!=VIBRATION || !sent,result)
    }

    fun background(overlay:Boolean,channelEnabled:Boolean,post:()->Boolean,request:()->Boolean):Result {
        if(!overlay){
            if(!post())return Result.POST_FAILED
            return if(channelEnabled)Result.CHANNEL else Result.MUTED
        }
        if(!channelEnabled)return Result.MUTED
        return if(request())Result.NOTIFICATION_REQUEST else Result.FAILED
    }
}
