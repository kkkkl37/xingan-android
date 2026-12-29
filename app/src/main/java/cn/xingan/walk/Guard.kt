package cn.xingan.walk

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.TextView
import android.widget.Toast
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.*
import java.util.concurrent.Executors
import android.hardware.*
import kotlin.math.abs

/** User-started, visible session. No reboot receiver, storage, audio or network. */
class Guard:Service(), LifecycleOwner,SensorEventListener {
    private val registry=LifecycleRegistry(this)
    override val lifecycle:Lifecycle get()=registry
    private val main=Handler(Looper.getMainLooper())
    private val pool=Executors.newSingleThreadExecutor()
    private val gate=Gate()
    private val nm by lazy{getSystemService(NotificationManager::class.java)}
    private val wm by lazy{getSystemService(WindowManager::class.java)}
    private val sensors by lazy{getSystemService(SensorManager::class.java)}
    private val prefs by lazy{getSharedPreferences("walk",MODE_PRIVATE)}
    private var overlay:TextView?=null
    private var provider:ProcessCameraProvider?=null
    private var vision:Vision?=null
    private var lastUi=0L
    private var lastAlert= -5000L
    private var flat=0L
    private var dark=0L
    private val emulated=Build.HARDWARE in listOf("ranchu","goldfish")
    private var lastFrame=0L
    private var nextAnalysis=0L
    private var lastNote=""
    private var frames=0
    private var stopRequested=false
    @Volatile private var active=false
    private val off=object:BroadcastReceiver(){
        override fun onReceive(c:Context,i:Intent){if(i.action==Intent.ACTION_SCREEN_OFF)end()}
    }
    companion object{
        const val STOP="cn.xingan.walk.STOP"
        const val PREVIEW="cn.xingan.walk.PREVIEW"
        const val TEST="cn.xingan.walk.TEST"
        const val LIVE="xing_session"
        private const val PREVIOUS_ALERT="xing_heads_up"
        const val ALERT="xing_heads_up_single"
        const val OVERLAY_ALERT="xing_overlay_pulse"
        fun useOverlay(c:Context)=Settings.canDrawOverlays(c) &&
            c.getSharedPreferences("walk",MODE_PRIVATE).getBoolean("guardOverlay",true)
        const val ON=81
        const val HIT=82
        var running=false
            private set
        var state="未开启"
            private set
        fun channels(nm:NotificationManager){
            nm.createNotificationChannel(NotificationChannel(LIVE,"守护状态",NotificationManager.IMPORTANCE_LOW).apply{setShowBadge(false)})
            // Android persists channel timing across application upgrades.
            // Never replace the user's choices on an existing single-pulse channel.
            if(nm.getNotificationChannel(ALERT)==null)createAlertChannel(nm)
            // The overlay supplies the banner. DEFAULT avoids a second heads-up.
            // The original alert channel stays the master mute for both paths.
            if(nm.getNotificationChannel(OVERLAY_ALERT)==null){
                val alert=nm.getNotificationChannel(ALERT)?:return
                nm.createNotificationChannel(NotificationChannel(OVERLAY_ALERT,"悬浮窗振动",NotificationManager.IMPORTANCE_DEFAULT).apply{
                    description="显示行安悬浮窗时，由系统请求一次振动。"
                    group=alert.group
                    lockscreenVisibility=alert.lockscreenVisibility
                    setShowBadge(false)
                    setSound(null,null)
                    vibrationPattern=Pulse.channelTiming
                })
            }
        }
        private fun createAlertChannel(nm:NotificationManager){
            val prior=nm.getNotificationChannel(PREVIOUS_ALERT)
            val importance=prior?.importance?:NotificationManager.IMPORTANCE_HIGH
            val channel=NotificationChannel(ALERT,"障碍弹窗 · 单次振动",importance).apply{
                description="后台守护的障碍提醒，每次只振动一次。"
                setSound(prior?.sound,prior?.audioAttributes)
                if(prior!=null){
                    group=prior.group
                    setShowBadge(prior.canShowBadge())
                    enableLights(prior.shouldShowLights())
                    lightColor=prior.lightColor
                    lockscreenVisibility=prior.lockscreenVisibility
                }
                if(prior?.shouldVibrate()!=false)vibrationPattern=Pulse.channelTiming
                else enableVibration(false)
            }
            nm.createNotificationChannel(channel)
        }
    }
    override fun onBind(i:Intent?)=null
    override fun onCreate(){
        super.onCreate()
        registry.currentState=Lifecycle.State.CREATED
        channels(nm)
        ContextCompat.registerReceiver(this,off,IntentFilter(Intent.ACTION_SCREEN_OFF),ContextCompat.RECEIVER_NOT_EXPORTED)
    }
    private fun home()=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE)
    private fun status(msg:String):Notification{
        val stop=PendingIntent.getService(this,1,Intent(this,Guard::class.java).setAction(STOP),PendingIntent.FLAG_IMMUTABLE)
        val n=Notification.Builder(this,LIVE).setSmallIcon(R.drawable.mark).setOngoing(true).setOnlyAlertOnce(true)
            .setContentTitle("行安 · 后置相机守护中").setContentText(msg).setContentIntent(home())
            .addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?,"停止守护",stop).build())
        if(Build.VERSION.SDK_INT>=31)n.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        return n.build()
    }
    override fun onStartCommand(i:Intent?,flags:Int,id:Int):Int{
        if(i?.action==STOP || i==null){end();return START_NOT_STICKY}
        if(i.action==PREVIEW && !active){
            // A short, user-initiated output check. Never open the lens for this action.
            main.removeCallbacksAndMessages(null)
            Toast.makeText(this,"5 秒后测试，请切换到其他应用",Toast.LENGTH_SHORT).show()
            main.postDelayed({if(!active)alert("测试提醒")},5000)
            main.postDelayed({if(!active)end()},11500)
            return START_NOT_STICKY
        }
        if(i.action==TEST){
            if(active){
                main.removeCallbacks(trial);main.postDelayed(trial,5000)
                Toast.makeText(this,"5 秒后测试，请切换到其他应用",Toast.LENGTH_SHORT).show()
            }else end()
            return START_NOT_STICKY
        }
        if(active)return START_NOT_STICKY
        try{
            require(nm.areNotificationsEnabled() && nm.getNotificationChannel(LIVE).importance>0)
            require(getSystemService(PowerManager::class.java).isInteractive)
            val note=status("正在启动相机，锁屏自动停止")
            if(Build.VERSION.SDK_INT>=30)startForeground(ON,note,ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA)
            else startForeground(ON,note)
            main.removeCallbacksAndMessages(null)
            running=true;active=true;state="正在启动"
            registry.currentState=Lifecycle.State.STARTED
            sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let{sensors.registerListener(this,it,SensorManager.SENSOR_DELAY_NORMAL)}
            lastUi=SystemClock.elapsedRealtime()
            val future=ProcessCameraProvider.getInstance(this)
            future.addListener({
                if(active)try{
                    val cam=future.get();provider=cam
                    val analysis=ImageAnalysis.Builder().setTargetResolution(if(emulated) android.util.Size(320,240) else android.util.Size(640,480))
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setTargetRotation(Surface.ROTATION_0).build()
                    analysis.setAnalyzer(pool){analyze(it)}
                    val bound=cam.bindToLifecycle(this,CameraSelector.DEFAULT_BACK_CAMERA,analysis)
                    bound.cameraInfo.cameraState.observe(this){if(active && it.error!=null)end("相机被占用或不可用，守护已停止")}
                }catch(e:Exception){end("相机启动失败，守护已停止")}
            },ContextCompat.getMainExecutor(this))
            monitor()
        }catch(e:Exception){end("请检查通知和相机权限后再开启")}
        return START_NOT_STICKY
    }
    private val trial=Runnable{if(active) alert("测试提醒")}
    private fun monitor(){
        if(!active)return
        if(!getSystemService(PowerManager::class.java).isInteractive || !nm.areNotificationsEnabled()
            || nm.getNotificationChannel(LIVE).importance==0){end();return}
        if(SystemClock.elapsedRealtime()-lastUi>2500)pause("等待有效画面")
        main.postDelayed({monitor()},600)
    }
    private fun analyze(frame:ImageProxy){
        try{
            val t=SystemClock.elapsedRealtime()
            if(!active||t<nextAnalysis||t-lastFrame<120)return
            lastFrame=t
            val bitmap=Vision.upright(frame)
            try{
                val dim=Vision.dark(bitmap)
                val boxes=if(dim)emptyList() else (vision?:Vision(applicationContext).also{vision=it}).detect(bitmap,t)
                val completed=SystemClock.elapsedRealtime()
                if(completed-t>1000)nextAnalysis=completed+1500
                main.post{if(active)present(t,boxes,dim)}
            }finally{if(!bitmap.isRecycled)bitmap.recycle()}
        }catch(e:Throwable){main.post{if(active)end("分析失败，守护已停止")}}
        finally{frame.close()}
    }
    private fun update(msg:String){
        state=msg
        if(msg!=lastNote){
            lastNote=msg;nm.notify(ON,status(msg))
            android.util.Log.i("WalkGuard",msg)
        }
    }
    private fun pause(msg:String){
        gate.pause();update("检测暂停 · "+msg+"，请抬头看路")
    }
    private fun present(t:Long,boxes:List<Box>,dim:Boolean){
        val now=SystemClock.elapsedRealtime()
        lastUi=now
        if(dim && dark==0L)dark=now
        if(!dim)dark=0
        if(++frames==1 || frames%100==0)android.util.Log.i("WalkGuard","Camera analyzed frames="+frames)
        when{
            flat!=0L && now-flat>800 -> return pause("请竖起手机")
            now-t>1000 -> return pause("画面处理过慢")
            dim && now-dark>450 -> return pause("光线过暗")
            dim -> {gate.pause();return}
        }
        update("正在检测 · 锁屏自动停止")
        val hit=gate.step(now,boxes,canNotify=now-lastAlert>=3000)
        if(hit!=null){lastAlert=now;alert(hit.message)}
    }
    private val hide=Runnable{removeBanner()}
    private fun removeBanner(){
        overlay?.let{runCatching{wm.removeViewImmediate(it)}};overlay=null
    }
    private fun alert(kind:String){
        if(!getSystemService(PowerManager::class.java).isInteractive)return
        val jump=prefs.getBoolean("jump",true)
        val label="行安  ·  "+kind+"，请抬头看路"
        removeBanner()
        main.removeCallbacks(hide)
        val displayed=useOverlay(this) && runCatching{
            val px=resources.displayMetrics.density
            val view=TextView(this).apply{
                text=label+"\n"+(if(jump)"停步后轻触返回行安" else "提醒将自动关闭")
                textSize=16f;setTextColor(ink);gravity=Gravity.CENTER
                background=GradientDrawable().apply{setColor(orange);cornerRadius=18*px}
                setPadding(12*px.toInt(),(14*px).toInt(),12*px.toInt(),(14*px).toInt())
                if(jump)setOnClickListener{removeBanner();runCatching{startActivity(Intent(this@Guard,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))}}
            }
            val lp=WindowManager.LayoutParams((resources.displayMetrics.widthPixels*.91f).toInt(),-2,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    (if(jump)0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),PixelFormat.TRANSLUCENT)
            lp.gravity=Gravity.TOP or Gravity.CENTER_HORIZONTAL;lp.y=(16*px).toInt()
            wm.addView(view,lp);overlay=view;main.postDelayed(hide,3600)
        }.isSuccess
        val channel=if(displayed)OVERLAY_ALERT else ALERT
        val result=Feedback.background(displayed,Pulse.channelEnabled(nm,displayed),post={
            runCatching{
                val n=Notification.Builder(this,channel).setSmallIcon(R.drawable.mark)
                    .setContentTitle(label).setContentText(if(jump)"停步后轻触返回行安" else "请留意前方")
                    .setAutoCancel(true).setOnlyAlertOnce(false).setTimeoutAfter(if(displayed)3600L else 5500L)
                    .setCategory(Notification.CATEGORY_EVENT)
                if(jump)n.setContentIntent(home())
                nm.notify(HIT,n.build())
            }.isSuccess
        },request={Pulse.send(this,background=true)})
        if(kind=="测试提醒")android.util.Log.i("WalkGuard","Feedback test active=$active overlay=$displayed result=$result")
        val message=Pulse.receipt(this,true,result)
        if(kind=="测试提醒" || result==Feedback.Result.POST_FAILED)
            Toast.makeText(this,message,Toast.LENGTH_LONG).show()
    }
    override fun onSensorChanged(e:SensorEvent){
        gate.motion(SystemClock.elapsedRealtime(),acceleration(e.values))
        if(abs(e.values[2])>9.2f){if(flat==0L)flat=SystemClock.elapsedRealtime()}else flat=0
    }
    override fun onAccuracyChanged(s:Sensor?,a:Int){}
    private fun end(msg:String?=null){
        if(stopRequested)return
        stopRequested=true;active=false
        if(msg!=null)Toast.makeText(this,msg,Toast.LENGTH_LONG).show()
        stopSelf()
    }
    override fun onTaskRemoved(rootIntent:Intent?){end()}
    override fun onDestroy(){
        active=false;running=false;state="未开启";main.removeCallbacksAndMessages(null)
        sensors.unregisterListener(this);unregisterReceiver(off);removeBanner()
        registry.currentState=Lifecycle.State.DESTROYED
        nm.cancel(HIT);stopForeground(STOP_FOREGROUND_REMOVE)
        pool.execute{vision?.close()};pool.shutdown()
        android.util.Log.i("WalkGuard","Session stopped; frames="+frames)
        super.onDestroy()
    }
}
