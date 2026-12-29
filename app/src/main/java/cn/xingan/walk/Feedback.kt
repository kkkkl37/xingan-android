package cn.xingan.walk

/** A visual notification with a vibrating channel already owns the pulse. */
object Feedback {
    const val BOTH=0
    const val TEXT=1
    const val VIBRATION=2

    enum class Result {
        TEXT_ONLY, REQUESTED, CHANNEL, MUTED, FAILED, POST_FAILED
    }
    data class Output(val banner:Boolean,val result:Result)

    fun foreground(mode:Int,request:()->Boolean):Output {
        if(mode==TEXT)return Output(true,Result.TEXT_ONLY)
        val sent=request()
        return Output(mode!=VIBRATION || !sent,if(sent)Result.REQUESTED else Result.FAILED)
    }

    fun background(overlay:Boolean,channelEnabled:Boolean,post:()->Boolean,request:()->Boolean):Result {
        if(!overlay){
            if(!post())return Result.POST_FAILED
            return if(channelEnabled)Result.CHANNEL else Result.MUTED
        }
        if(!channelEnabled)return Result.MUTED
        return if(request())Result.REQUESTED else Result.FAILED
    }
}
