package cn.xingan.walk

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.*

/** One finite pattern per event. No alarm usage, policy override or channel reset. */
object Pulse {
    val pattern get()=longArrayOf(0,340,150,420)

    @Suppress("DEPRECATION")
    private fun motor(c:Context):Vibrator? {
        val manager=if(Build.VERSION.SDK_INT>=31) c.getSystemService(VibratorManager::class.java) else null
        val primary=if(Build.VERSION.SDK_INT>=31) manager?.defaultVibrator else null
        if(primary?.hasVibrator()==true)return primary
        if(Build.VERSION.SDK_INT>=31 && manager!=null){
            for(id in manager.vibratorIds){
                val v=manager.getVibrator(id)
                if(v.hasVibrator())return v
            }
        }
        return c.getSystemService(Vibrator::class.java)?.takeIf{it.hasVibrator()}
    }

    fun available(c:Context)=runCatching{motor(c)!=null}.getOrDefault(false)

    @Suppress("DEPRECATION")
    fun send(c:Context,notification:Boolean):Boolean {
        val v=runCatching{motor(c)}.getOrNull()?:return false
        fun play(effect:VibrationEffect) {
            when{
                !notification->v.vibrate(effect)
                Build.VERSION.SDK_INT>=33->v.vibrate(effect,VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_NOTIFICATION).build())
                else->v.vibrate(effect,AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
            }
        }
        return try {
            val effect=if(v.hasAmplitudeControl())
                VibrationEffect.createWaveform(pattern,intArrayOf(0,255,0,255),-1)
                else VibrationEffect.createWaveform(pattern,-1)
            play(effect)
            true
        }catch(_:SecurityException){false}
        catch(_:RuntimeException){
            runCatching{play(VibrationEffect.createOneShot(550,VibrationEffect.DEFAULT_AMPLITUDE))}.isSuccess
        }
    }

    // A successful API call cannot confirm physical vibration. Keep only the
    // latest result per route in process memory, without camera or object data.
    private var lastFront=""
    private var lastGuard=""
    fun receipt(c:Context,background:Boolean,result:Feedback.Result):String {
        val where=if(background)"后台" else "前台"
        val stamp=android.text.format.DateFormat.format("HH:mm:ss",System.currentTimeMillis())
        val msg=when(result){
            Feedback.Result.TEXT_ONLY->"仅文字，未请求振动"
            Feedback.Result.ORDINARY_REQUEST->"已请求普通双振"
            Feedback.Result.NOTIFICATION_REQUEST->if(background)"悬浮窗已请求通知双振" else "已请求通知双振"
            Feedback.Result.MUTED->"通知振动受限，请检查障碍弹窗通道"
            Feedback.Result.CHANNEL->if(available(c))"通知已发，振动由系统处理" else "通知已发，未检测到振动器"
            Feedback.Result.FAILED->if(available(c))"振动请求失败" else "未检测到振动器"
            Feedback.Result.POST_FAILED->"发送通知失败，请检查通知权限"
        }
        val line="$where $stamp · $msg"
        if(background)lastGuard=line else lastFront=line
        return msg
    }

    fun channelEnabled(nm:NotificationManager):Boolean {
        val ch=nm.getNotificationChannel(Guard.ALERT)?:return false
        return nm.areNotificationsEnabled() && ch.importance>=NotificationManager.IMPORTANCE_DEFAULT && ch.shouldVibrate()
    }

    fun report(c:Context):String {
        val nm=c.getSystemService(NotificationManager::class.java)
        Guard.channels(nm)
        val sound=when(c.getSystemService(AudioManager::class.java).ringerMode){
            AudioManager.RINGER_MODE_SILENT->"静音"
            AudioManager.RINGER_MODE_VIBRATE->"振动"
            else->"响铃"
        }
        val channel=nm.getNotificationChannel(Guard.ALERT)
        val setting=when{
            !nm.areNotificationsEnabled()->"行安通知未允许"
            channel==null || channel.importance==0->"障碍弹窗已关闭"
            !channel.shouldVibrate()->"障碍弹窗的振动已关闭"
            channel.importance<NotificationManager.IMPORTANCE_DEFAULT->"障碍弹窗为静默通知"
            else->"障碍弹窗允许振动"
        }
        val filter=when(nm.currentInterruptionFilter){
            NotificationManager.INTERRUPTION_FILTER_ALL->"勿扰关闭"
            NotificationManager.INTERRUPTION_FILTER_UNKNOWN->"勿扰状态未知"
            else->"勿扰可能限制提醒"
        }
        val hardware=if(available(c)) "检测到振动器" else "系统未报告振动器"
        return listOf("$hardware · $sound · $filter",setting,lastFront,lastGuard)
            .filter{it.isNotEmpty()}.joinToString("\n")
    }
}
