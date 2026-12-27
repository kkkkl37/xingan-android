package cn.xingan.walk

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.hardware.*
import android.os.*
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

class MainActivity: ComponentActivity(), SensorEventListener {
    private val worker=Executors.newSingleThreadExecutor()
    private val handler=Handler(Looper.getMainLooper())
    private val gate=Gate()
    private var provider:ProcessCameraProvider?=null
    private var detector:Vision?=null // worker only
    private var previousTime=0L
    private var lastUI=0L
    @Volatile private var token=0
    private var live=false
    private var demo=false
    private var photo=false
    private val prefs by lazy { getSharedPreferences("walk",MODE_PRIVATE) }
    private var mode=0
    private val pick=registerForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null) readPhoto(uri)
    }
    private var flatSince=0L
    private var darkSince=0L
    private var count=0
    private var pending=false
    private val vibrator by lazy { getSystemService(Vibrator::class.java) }
    private val sensors by lazy { getSystemService(SensorManager::class.java) }
    private val cameraPermission=registerForActivityResult(ActivityResultContracts.RequestPermission()){ok->
        if(ok){ pending=true; if(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) begin() }
        else idle("相机未授权，可先用模拟演示")
    }
    private lateinit var scene:Scene
    private lateinit var preview:PreviewView
    private lateinit var title:TextView
    private lateinit var subtitle:TextView
    private lateinit var status:TextView
    private lateinit var primary:TextView
    private lateinit var replay:TextView
    private lateinit var test:TextView
    private lateinit var badge:TextView
    private lateinit var alarm:TextView
    private lateinit var guide:TextView
    private lateinit var foot:TextView
    // Older software-rendered emulators cannot reliably composite a camera TextureView.
    private val softwarePreview=Build.HARDWARE in listOf("ranchu","goldfish")
    private lateinit var frames:ImageView
    private fun dp(x:Int)=(x*resources.displayMetrics.density).roundToInt()
    private val wide=ViewGroup.LayoutParams.MATCH_PARENT
    private val wrap=ViewGroup.LayoutParams.WRAP_CONTENT
    private fun lp(w:Int=wide,h:Int=wrap,weight:Float=0f)=LinearLayout.LayoutParams(w,h,weight)
    private fun bg(fill:Int,r:Int)=GradientDrawable().apply{setColor(fill);cornerRadius=dp(r).toFloat()}
    private fun label(t:String,sp:Int,c:Int=ink,b:Boolean=false)=TextView(this).apply{
        text=t;textSize=sp.toFloat();setTextColor(c);gravity=Gravity.CENTER_VERTICAL
        if(b)typeface=Typeface.DEFAULT_BOLD
        includeFontPadding=false
    }
    private fun button(t:String,main:Boolean=false,action:()->Unit)=label(t,if(main)18 else 14,if(main)Color.WHITE else pine,true).apply{
        gravity=Gravity.CENTER
        isFocusable=true;background=bg(if(main)pine else 0xffe2ede4.toInt(),17)
        setOnClickListener{action()}
        foreground=android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x24005544),null,null)
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(sand)}
        root.setPadding(dp(20),dp(12),dp(20),dp(10))
        setContentView(root)
        if(Build.VERSION.SDK_INT>=35) root.setOnApplyWindowInsetsListener{v,insets->
            val safe=insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val top=safe.top
            val bottom=safe.bottom
            v.setPadding(dp(20),dp(12)+top,dp(20),dp(10)+bottom);insets
        }
        val head=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL}
        head.addView(ImageView(this).apply{setImageResource(R.drawable.mark)},lp(dp(36),dp(36)))
        head.addView(label("  行安",23,ink,true),lp(0,wrap,1f))
        mode=prefs.getInt("alert",0)
        badge=button("提醒设置"){options()}.apply{setPadding(dp(14),dp(10),dp(14),dp(10))}
        head.addView(badge)
        root.addView(head,lp(wide,dp(44)))
        title=label("",25,ink,true)
        root.addView(title,lp().apply{topMargin=dp(14)})
        subtitle=label("",14,0xff48615c.toInt())
        root.addView(subtitle,lp().apply{topMargin=dp(6);bottomMargin=dp(14)})
        val panel=FrameLayout(this).apply{background=bg(ink,24);clipToOutline=true}
        preview=PreviewView(this).apply{
            implementationMode=PreviewView.ImplementationMode.COMPATIBLE
            scaleType=PreviewView.ScaleType.FILL_CENTER
        }
        panel.addView(preview,FrameLayout.LayoutParams(wide,wide))
        frames=ImageView(this).apply {scaleType=ImageView.ScaleType.CENTER_CROP}
        panel.addView(frames,FrameLayout.LayoutParams(wide,wide))
        scene=Scene(this)
        panel.addView(scene,FrameLayout.LayoutParams(wide,wide))
        status=label("",12,Color.WHITE,true).apply{
            gravity=Gravity.CENTER;setPadding(dp(12),dp(8),dp(12),dp(8));background=bg(0xdb133831.toInt(),15)
        }
        panel.addView(status,FrameLayout.LayoutParams(wrap,wrap,Gravity.TOP or Gravity.START).apply{leftMargin=dp(12);topMargin=dp(12)})
        guide=label("隐藏框",12,ink,true).apply{
            gravity=Gravity.CENTER;background=bg(sand,17)
            setOnClickListener{
                scene.guide=!scene.guide; text=if(scene.guide)"隐藏框" else "显示框";scene.invalidate()
            }
        }
        panel.addView(guide,FrameLayout.LayoutParams(dp(68),dp(34),Gravity.TOP or Gravity.END).apply{rightMargin=dp(12);topMargin=dp(12)})
        alarm=label("",22,ink,true).apply{gravity=Gravity.CENTER;background=bg(orange,19);visibility=View.GONE}
        panel.addView(alarm,FrameLayout.LayoutParams(wide,dp(76),Gravity.CENTER).apply{leftMargin=dp(13);rightMargin=dp(13)})
        root.addView(panel,lp(wide,0,1f))
        foot=label("",13,0xff47635e.toInt()).apply{gravity=Gravity.CENTER}
        root.addView(foot,lp(wide,dp(52)))
        primary=button("",true){
            if(live||demo||photo)idle()
            else if(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED) begin()
            else cameraPermission.launch(Manifest.permission.CAMERA)
        }
        root.addView(primary,lp(wide,dp(56)))
        val row=LinearLayout(this)
        replay=button("模拟演示"){simulate()}
        test=button("测试提醒"){warn("测试")}
        row.addView(button("照片检测"){
            idle()
            try{pick.launch(arrayOf("image/*"))}catch(e:android.content.ActivityNotFoundException){idle("未找到系统选图工具")}
        },lp(0,wide,1f))
        row.addView(replay,lp(0,wide,1f).apply{rightMargin=dp(7);leftMargin=dp(7)})
        row.addView(test,lp(0,wide,1f))
        root.addView(row,lp(wide,dp(47)).apply{topMargin=dp(10)})
        root.addView(label("请在安全处停步操作，未提醒也要留意路况",12,0xff536861.toInt()).apply{gravity=Gravity.CENTER},lp(wide,dp(38)))
        idle()
    }
    override fun onResume(){super.onResume();if(pending) begin()}
    override fun onPause(){
        if(live||demo||photo||alarm.visibility==View.VISIBLE) idle()
        super.onPause()
    }
    override fun onDestroy(){
        worker.execute {detector?.close();detector=null}
        worker.shutdown(); super.onDestroy()
    }
    private fun idle(message:String="后置相机未开启"){
        live=false;demo=false;photo=false;token++;pending=false
        frames.scaleType=ImageView.ScaleType.CENTER_CROP;scene.photoRatio=0f
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        handler.removeCallbacksAndMessages(null)
        vibrator?.cancel();sensors.unregisterListener(this)
        provider?.unbindAll();preview.visibility=View.INVISIBLE
        frames.setImageDrawable(null);status.visibility=View.VISIBLE
        gate.reset();scene.camera=false;scene.demo=false;scene.boxes=emptyList();scene.invalidate()
        guide.visibility=View.GONE;alarm.visibility=View.GONE
        title.text="出发前，先看路"
        subtitle.text="识别前方行人和自行车，提醒你抬头。"
        badge.text="提醒设置";badge.isEnabled=true;status.text=message
        primary.text="开启后置相机";primary.background=bg(pine,17)
        replay.text="模拟演示";test.text="测试提醒"
        foot.text=alertName()+"   ·   画面仅在本机处理"
    }
    private val clearAlarm=Runnable{alarm.visibility=View.GONE}
    private fun warn(kind:String){
        val buzz=vibrator?.hasVibrator()==true && mode!=1
        if(buzz) vibrator.vibrate(VibrationEffect.createOneShot(180,VibrationEffect.DEFAULT_AMPLITUDE))
        if(mode==2 && buzz)return
        alarm.text=kind+" · 请抬头看路"
        alarm.visibility=View.VISIBLE;alarm.announceForAccessibility(alarm.text)
        handler.removeCallbacks(clearAlarm);handler.postDelayed(clearAlarm,1500)
    }
    private fun simulate(){
        idle();demo=true;scene.demo=true;scene.guide=true;guide.text="隐藏框";guide.visibility=View.VISIBLE
        title.text="路边停车，还是挡路？";subtitle.text="模拟数据演示，未调用摄像头。"
        badge.text="模拟演示";badge.isEnabled=false;primary.text="结束演示";replay.text="重新演示"
        var i=0
        val id=token
        fun tick(){
            if(token!=id)return
            val x=.875f-.375f*((i-10)/16f).coerceIn(0f,1f)
            scene.shift=x
            val b=Box("bicycle",x-.115f,.78f-32f/255,x+.115f,.78f+16f/255)
            scene.boxes=listOf(b);scene.invalidate()
            val hit=gate.step(100L*i,listOf(b))
            if(hit!=null)warn("模拟")
            status.text=if(!b.inLane)"路边 · 不提醒" else if(i<18)"进入通道 · 判断中" else "通道内 · 已提醒"
            foot.text=when {
                !b.inLane->"自行车在通道外，手机保持安静"
                i<18->"正在判断目标是否持续占用通道"
                else->"同一目标触发后，5 秒内不重复提醒"
            }
            i++
            if(i<48)handler.postDelayed({tick()},100)
        }
        tick()
    }
    private fun alertName()=when{
        vibrator?.hasVibrator()!=true -> "仅文字（无振动器）"
        mode==2 -> "仅振动"
        mode==1 -> "仅文字"
        else -> "振动和文字"
    }

    private fun options(){
        if(live||demo||photo)return
        val has=vibrator?.hasVibrator()==true
        val choices=if(has)arrayOf("振动和文字","仅文字","仅振动") else arrayOf("仅文字（本机无振动器）")
        android.app.AlertDialog.Builder(this).setTitle("提醒方式")
            .setSingleChoiceItems(choices,if(has)mode else 0){dialog,i->
                mode=if(has)i else 1
                prefs.edit().putInt("alert",mode).apply()
                dialog.dismiss();idle()
            }.setNegativeButton("取消",null)
            .setPositiveButton("测试当前方式"){_,_->warn("测试")}.show()
    }
    private fun readPhoto(uri:android.net.Uri){
        idle();photo=true
        val id=token
        scene.camera=true;scene.guide=true;scene.invalidate()
        frames.scaleType=ImageView.ScaleType.FIT_CENTER
        title.text="照片检测";subtitle.text="单张图片只显示位置，不触发步行提醒。"
        status.visibility=View.GONE;badge.text="离线分析";badge.isEnabled=false
        foot.text="正在本机识别，请稍候…";primary.text="返回首页"
        worker.execute {
            try {
                val image=PhotoReader.decode(contentResolver,uri)
                runOnUiThread{if(id==token) {
                    scene.photoRatio=image.width.toFloat()/image.height
                    frames.setImageBitmap(image);scene.invalidate()
                }}
                val model=detector?:Vision(applicationContext).also{detector=it}
                val copy=image.copy(Bitmap.Config.ARGB_8888,false)
                val boxes=model.detect(copy,SystemClock.elapsedRealtime())
                runOnUiThread{if(id==token){
                    scene.boxes=boxes;scene.invalidate()
                    title.text="识别到 "+boxes.size+" 个目标"
                    val active=boxes.count{it.inLane}
                    badge.text="照片检测"
                    subtitle.text=if(boxes.isEmpty()) "未检出行人或自行车，仍需留意路况。" else
                        "行人 "+boxes.count{it.kind=="person"}+"  ·  自行车 "+boxes.count{it.kind=="bicycle"}+"  ·  区域内 "+active
                    foot.text="虚线框为判断区域，照片不会触发提醒"
                }}
            }catch(e:Throwable){
                runOnUiThread{if(id==token)idle("无法读取图片，请重选")}
            }
        }
    }
    private fun begin(){
        idle();live=true;scene.camera=true;scene.guide=true;scene.invalidate()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        count=0;flatSince=0;darkSince=0;lastUI=SystemClock.elapsedRealtime()
        guide.visibility=View.VISIBLE;guide.text="隐藏框";preview.visibility=View.VISIBLE
        title.text="前方检测";subtitle.text="请将后置镜头朝向前方，保持视野清晰。"
        status.text="正在启动…";primary.text="停止检测";primary.background=bg(ink,17)
        foot.text="正在加载离线模型";badge.text="相机开启";badge.isEnabled=false
        sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sensors.registerListener(this,it,SensorManager.SENSOR_DELAY_NORMAL)
        }
        val id=token
        val future=ProcessCameraProvider.getInstance(this)
        future.addListener({
            if(id!=token)return@addListener
            try {
                provider=future.get()
                if(!provider!!.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)){
                    idle("未找到后置镜头");return@addListener
                }
                preview.post { if(token==id) bind(id) }
            }catch(e:Exception){error(id,e)}
        },ContextCompat.getMainExecutor(this))
        fun check(){
            if(id!=token)return
            if(SystemClock.elapsedRealtime()-lastUI>2500)pause("等待有效画面")
            handler.postDelayed({check()},600)
        }
        check()
    }
    private fun bind(id:Int){
        try{
            val viewPort=preview.viewPort ?: run{handler.postDelayed({if(id==token)bind(id)},120);return}
            val group=UseCaseGroup.Builder().setViewPort(viewPort)
            if(!softwarePreview) {
                group.addUseCase(Preview.Builder().build().apply{setSurfaceProvider(preview.surfaceProvider)})
            }
            val analyzer=ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setTargetResolution(if(softwarePreview) android.util.Size(320,240) else android.util.Size(640,480)).build()
            analyzer.setAnalyzer(worker){frame->
                try{
                    if(id!=token)return@setAnalyzer
                    val time=SystemClock.elapsedRealtime()
                    if(time-previousTime < (if(softwarePreview) 220 else 85))return@setAnalyzer
                    previousTime=time
                    val bmp=Vision.upright(frame)
                    try{
                        // MPImage.close() recycles its input. Never render that bitmap directly.
                        if(softwarePreview){
                            val still=bmp.copy(Bitmap.Config.ARGB_8888,false)
                            runOnUiThread { if(id==token)frames.setImageBitmap(still) else still.recycle() }
                        }
                        val dim=Vision.dark(bmp)
                        if(detector==null) detector=Vision(applicationContext)
                        val found=if(dim) emptyList() else detector!!.detect(bmp,time)
                        runOnUiThread{
                            if(id==token){
                                present(time,found,dim)
                            }
                        }
                    }finally {if(!bmp.isRecycled)bmp.recycle()}
                }catch(e:Throwable){runOnUiThread{error(id,e)}}
                finally {frame.close()}
            }
            provider!!.bindToLifecycle(this,CameraSelector.DEFAULT_BACK_CAMERA,group.addUseCase(analyzer).build())
        }catch(e:Exception){error(id,e)}
    }
    private fun error(id:Int,e:Throwable){
        if(id==token){
            android.util.Log.e("Walk","Camera or model failed",e)
            idle("启动失败，请重试或使用模拟演示")
        }
    }
    private fun pause(msg:String){
        gate.reset();scene.boxes=emptyList();scene.invalidate()
        status.text="检测暂停";foot.text=msg+"，请抬头看路"
    }
    private fun present(time:Long,found:List<Box>,dim:Boolean){
        val now=SystemClock.elapsedRealtime()
        lastUI=now
        if(dim && darkSince==0L)darkSince=now
        if(!dim)darkSince=0L
        when{
            flatSince!=0L && now-flatSince>800 -> return pause("请将手机竖起")
            dim && now-darkSince>450 -> return pause("过暗或镜头被遮挡")
            now-time>1000 -> return pause("画面处理过慢")
            dim -> { gate.reset();return }
        }
        scene.boxes=found;scene.invalidate()
        val hit=gate.step(time,found)
        if(hit!=null){count++;warn(hit.name)}
        val inside=found.firstOrNull{it.inLane}
        status.text=when {
            inside!=null -> "前方 · "+inside.name
            found.isNotEmpty() -> "通道外 · "+found.first().name
            else -> "检测中"
        }
        foot.text="识别 "+found.size+" 个目标    ·    提醒 "+count+" 次    ·    "+(now-time)+" ms"
    }
    override fun onSensorChanged(event:SensorEvent){
        if(!live)return
        if(abs(event.values[2])>9.2f){
            if(flatSince==0L)flatSince=SystemClock.elapsedRealtime()
        } else flatSince=0
    }
    override fun onAccuracyChanged(sensor:Sensor?,accuracy:Int){}
}
