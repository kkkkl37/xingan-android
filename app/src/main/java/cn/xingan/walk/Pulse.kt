package cn.xingan.walk

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.*

/** One finite pattern per event. No alarm usage, policy override or channel reset. */
object Pulse {
    const val DURATION_MS=500L
    // NotificationChannel timing is [initial delay, on duration].
    val channelTiming get()=longArrayOf(0L,DURATION_MS)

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
    fun send(c:Context,background:Boolean=false):Boolean {
        val v=runCatching{motor(c)}.getOrNull()?:return false
        return try {
            val effect=VibrationEffect.createOneShot(DURATION_MS,VibrationEffect.DEFAULT_AMPLITUDE)
            // Android requires notification usage for a background overlay.
            // The effect itself is the same one-shot on every API level.
            when{
                !background -> v.vibrate(effect)
                Build.VERSION.SDK_INT>=33 -> v.vibrate(effect,VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_NOTIFICATION).build())
                else -> v.vibrate(effect,AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
            }
            true
        }catch(_:RuntimeException){false}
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
            Feedback.Result.REQUESTED->"已请求一次普通振动"
            Feedback.Result.MUTED->"通知振动受限，请在守护设置中检查"
            Feedback.Result.OVERLAY_CHANNEL->"悬浮窗已显示，已向系统请求振动"
            Feedback.Result.CHANNEL->"系统横幅已请求，振动由系统处理"
            Feedback.Result.FAILED->if(available(c))"振动请求失败" else "未检测到振动器"
            Feedback.Result.POST_FAILED->"发送通知失败，请检查通知权限"
        }
        val line="$where $stamp · $msg"
        if(background)lastGuard=line else lastFront=line
        return msg
    }

    private fun permitted(nm:NotificationManager,id:String):Boolean {
        val ch=nm.getNotificationChannel(id)?:return false
        val group=ch.group
        if(Build.VERSION.SDK_INT>=28 && group!=null && nm.getNotificationChannelGroup(group)?.isBlocked==true)return false
        return ch.importance>=NotificationManager.IMPORTANCE_DEFAULT && ch.shouldVibrate()
    }

    fun channelEnabled(nm:NotificationManager,overlay:Boolean)=
        nm.areNotificationsEnabled() && permitted(nm,Guard.ALERT) &&
            (!overlay || permitted(nm,Guard.OVERLAY_ALERT))

    fun settingsChannel(nm:NotificationManager,overlay:Boolean)=
        if(overlay && permitted(nm,Guard.ALERT))Guard.OVERLAY_ALERT else Guard.ALERT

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
            !permitted(nm,Guard.ALERT)->"障碍弹窗通知组已停用"
            Guard.useOverlay(c) && !permitted(nm,Guard.OVERLAY_ALERT)->"悬浮窗振动已关闭或静默，请点「管理通知和振动」"
            Guard.useOverlay(c)->"悬浮窗振动已允许 · 单次 0.5 秒"
            else->"系统横幅振动已允许 · 单次 0.5 秒"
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
