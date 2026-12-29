package cn.xingan.walk

/** A visual notification with a vibrating channel already owns the pulse. */
object Feedback {
    const val BOTH=0
    const val TEXT=1
    const val VIBRATION=2

    enum class Result {
        TEXT_ONLY, REQUESTED, CHANNEL, OVERLAY_CHANNEL, MUTED, FAILED, POST_FAILED
    }
    data class Output(val banner:Boolean,val result:Result)

    fun foreground(mode:Int,request:()->Boolean):Output {
        if(mode==TEXT)return Output(true,Result.TEXT_ONLY)
        val sent=request()
        return Output(mode!=VIBRATION || !sent,if(sent)Result.REQUESTED else Result.FAILED)
    }

    // The regular notification owns both outputs. For an overlay use a
    // non-heads-up notification so the system still owns the vibration.
    fun background(overlay:Boolean,channelEnabled:Boolean,post:()->Boolean,request:()->Boolean):Result {
        if(!overlay){
            if(!post())return Result.POST_FAILED
            return if(channelEnabled)Result.CHANNEL else Result.MUTED
        }
        if(!channelEnabled)return Result.MUTED
        if(post())return Result.OVERLAY_CHANNEL
        // Only a synchronous posting failure may use the direct fallback.
        // Never guess whether a successful request moved the motor.
        return if(request())Result.REQUESTED else Result.FAILED
    }
}
