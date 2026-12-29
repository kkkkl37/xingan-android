package cn.xingan.walk

import android.Manifest
import android.content.Intent
import android.provider.Settings
import android.app.NotificationManager
import android.net.Uri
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
    private lateinit var guardButton:TextView
    private lateinit var photoButton:TextView
    private var guarded=false
    private var launchGuard=false
    private val permissions=registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){grants->
        if(grants.values.all{it}){
            launchGuard=true
            if(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))startGuard()
        }else Toast.makeText(this,"后台守护需要相机和通知权限",Toast.LENGTH_LONG).show()
    }
    private val refresh=object:Runnable{
        override fun run(){
            if(guarded!=Guard.running){
                guarded=Guard.running
                idle()
            }
            if(guarded)showGuard()
            handler.removeCallbacks(this);handler.postDelayed(this,600)
        }
    }
    private fun showGuard(){
        title.text="后台守护中"
        subtitle.text="可切换应用，锁屏或停止守护后关闭相机。"
        primary.text="停止守护";primary.background=bg(0xff9d3622.toInt(),17)
        status.text="后置相机 · 运行中";foot.text=Guard.state
        test.text="延时测试";badge.text="守护设置"
        for(b in listOf(photoButton,replay)){b.isEnabled=false;b.alpha=.44f}
        guardButton.text="守护设置  ·  "+(if(Settings.canDrawOverlays(this))"悬浮窗" else "系统通知")
    }
    private fun startGuard(){
        launchGuard=false
        if(Guard.running)return
        val nm=getSystemService(NotificationManager::class.java)
        Guard.channels(nm)
        if(!nm.areNotificationsEnabled()||nm.getNotificationChannel(Guard.LIVE).importance==0||
            (!Settings.canDrawOverlays(this)&&nm.getNotificationChannel(Guard.ALERT).importance==0)){
            Toast.makeText(this,"请先允许守护状态和障碍弹窗通知",Toast.LENGTH_LONG).show()
            runCatching{startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName))}
            return
        }
        idle()
        runCatching{startForegroundService(Intent(this,Guard::class.java))}
            .onFailure{Toast.makeText(this,"启动失败，请检查相机与通知权限",Toast.LENGTH_LONG).show()}
    }
    private fun guardOptions(){
        if(live||demo||photo)return
        Guard.channels(getSystemService(NotificationManager::class.java))
        val has=Settings.canDrawOverlays(this)
        val box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(24),dp(12),dp(24),0)}
        box.addView(label("切换应用后继续使用后置相机，仅在本机分析。锁屏或从通知栏停止。",15))
        box.addView(label("外框看人车，中框看门墙，内框看脚下。楼梯起止为估计，请全程观察脚下。",14,pine).apply{setPadding(0,dp(10),0,dp(6))})
        box.addView(CheckBox(this).apply{
            text="点按提醒返回行安";isChecked=prefs.getBoolean("jump",true)
            setOnCheckedChangeListener{_,v->prefs.edit().putBoolean("jump",v).apply()}
        })
        box.addView(label(if(has)"已开启悬浮窗，可跨应用显示。" else "当前用系统通知，请允许横幅。也可授权悬浮窗。",14))
        box.addView(button(if(has)"管理悬浮窗权限" else "开启悬浮窗（可选）"){
            runCatching{startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+packageName)))}
                .onFailure{Toast.makeText(this,"请在系统设置中开启悬浮窗",Toast.LENGTH_SHORT).show()}
        },lp(wide,dp(43)).apply{topMargin=dp(8)})
        box.addView(button("管理通知和振动"){
            Guard.channels(getSystemService(NotificationManager::class.java))
            runCatching{startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE,packageName).putExtra(Settings.EXTRA_CHANNEL_ID,Guard.ALERT))}
        },lp(wide,dp(43)).apply{topMargin=dp(6)})
        box.addView(label(Pulse.report(this),13,pine).apply{setPadding(0,dp(8),0,0);settingsReport=this})
        box.addView(label(if(has)"悬浮窗显示时由行安请求通知振动，仍遵守通知通道设置。"
            else "系统通知负责振动。请检查「障碍弹窗」的振动开关。",13).apply{setPadding(0,dp(6),0,0)})
        val dialog=android.app.AlertDialog.Builder(this).setTitle("后台守护")
            .setView(ScrollView(this).apply{addView(box)})
            .setNegativeButton("关闭",null)
        if(!Guard.running)dialog.setNeutralButton("试弹窗和振动"){_,_->
            val nm=getSystemService(NotificationManager::class.java)
            if(!Settings.canDrawOverlays(this) && (!nm.areNotificationsEnabled() || nm.getNotificationChannel(Guard.ALERT).importance==0)){
                Toast.makeText(this,"请先允许悬浮窗或开启通知",Toast.LENGTH_LONG).show()
            }else startService(Intent(this,Guard::class.java).setAction(Guard.PREVIEW))
        }
        if(!Guard.running)dialog.setPositiveButton("开启守护"){_,_->
            val asks=mutableListOf(Manifest.permission.CAMERA)
            if(Build.VERSION.SDK_INT>=33)asks+=Manifest.permission.POST_NOTIFICATIONS
            val needed=asks.filter{checkSelfPermission(it)!=PackageManager.PERMISSION_GRANTED}
            if(needed.isEmpty())startGuard() else permissions.launch(needed.toTypedArray())
        }
        dialog.setOnDismissListener{settingsReport=null}.show()
    }
    private val prefs by lazy { getSharedPreferences("walk",MODE_PRIVATE) }
    private var mode=0
    private var settingsReport:TextView?=null
    private fun updateReport(){
        settingsReport?.let{it.text=Pulse.report(this)}
    }
    private val pick=registerForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null) readPhoto(uri)
    }
    private var flatSince=0L
    private var darkSince=0L
    private var count=0
    private var pending=false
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
        head.addView(label("  行安",23,ink,true))
        head.addView(label("  0.5.1",12,0xff48615c.toInt()),lp(0,wrap,1f))
        mode=prefs.getInt("alert",0)
        badge=button("提醒设置"){if(Guard.running)guardOptions() else options()}.apply{setPadding(dp(14),dp(10),dp(14),dp(10))}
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
                if(!live && !photo && !demo){showScope();return@setOnClickListener}
                scene.guide=!scene.guide; text=if(scene.guide)"隐藏框" else "显示框";scene.invalidate()
            }
        }
        panel.addView(guide,FrameLayout.LayoutParams(dp(68),dp(34),Gravity.TOP or Gravity.END).apply{rightMargin=dp(12);topMargin=dp(12)})
        alarm=label("",20,ink,true).apply{gravity=Gravity.CENTER;background=bg(orange,19);visibility=View.GONE}
        panel.addView(alarm,FrameLayout.LayoutParams(wide,dp(76),Gravity.CENTER).apply{leftMargin=dp(13);rightMargin=dp(13)})
        root.addView(panel,lp(wide,0,1f))
        foot=label("",13,0xff47635e.toInt()).apply{gravity=Gravity.CENTER}
        root.addView(foot,lp(wide,dp(52)))
        primary=button("",true){
            if(Guard.running)stopService(Intent(this,Guard::class.java))
            else if(live||demo||photo)idle()
            else if(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED) begin()
            else cameraPermission.launch(Manifest.permission.CAMERA)
        }
        root.addView(primary,lp(wide,dp(51)))
        guardButton=button("后台守护  ·  切换应用后继续检测"){guardOptions()}
        root.addView(guardButton,lp(wide,dp(43)).apply{topMargin=dp(8)})
        val row=LinearLayout(this)
        replay=button("模拟演示"){
            if(demo)simulate(scene.stairDemo)
            else android.app.AlertDialog.Builder(this).setTitle("模拟演示 · 不调用相机")
                .setItems(arrayOf("自行车进入外框","楼梯起点和末端")){_,i->simulate(i==1)}
                .setNegativeButton("取消",null).show()
        }
        test=button("测试提醒"){if(Guard.running)startService(Intent(this,Guard::class.java).setAction(Guard.TEST)) else warn("测试")}
        photoButton=button("照片检测"){
            idle()
            try{pick.launch(arrayOf("image/*"))}catch(e:android.content.ActivityNotFoundException){idle("未找到系统选图工具")}
        }
        row.addView(photoButton,lp(0,wide,1f))
        row.addView(replay,lp(0,wide,1f).apply{rightMargin=dp(7);leftMargin=dp(7)})
        row.addView(test,lp(0,wide,1f))
        root.addView(row,lp(wide,dp(47)).apply{topMargin=dp(10)})
        root.addView(label("请在安全处停步操作，未提醒也要留意路况",12,0xff536861.toInt()).apply{gravity=Gravity.CENTER},lp(wide,dp(38)))
        idle()
    }
    override fun onResume(){super.onResume();updateReport();handler.removeCallbacks(refresh);refresh.run()
        if(launchGuard)startGuard() else if(pending && !Guard.running)begin()}
    override fun onPause(){
        if(live||demo||photo||alarm.visibility==View.VISIBLE) idle()
        handler.removeCallbacks(refresh);super.onPause()
    }
    override fun onDestroy(){
        worker.execute {detector?.close();detector=null}
        worker.shutdown(); super.onDestroy()
    }
    private fun showScope(){
        val body=LinearLayout(this).apply{
            orientation=LinearLayout.VERTICAL
            setPadding(dp(22),dp(4),dp(22),dp(16))
        }
        fun section(name:String,desc:String){
            body.addView(label(name,16,pine,true),lp().apply{topMargin=dp(12)})
            body.addView(label(desc,14).apply{setLineSpacing(dp(3).toFloat(),1f)},lp().apply{topMargin=dp(5)})
        }
        section("外框 · 留意移动目标","行人、自行车、汽车、摩托车、猫狗、滑板和球等。可见不代表正在移动。")
        section("中框 · 留意前方设施","门墙、停车计费柱等。推车、轮椅、围栏、闸机和梯子由区域推测，不能精确定位。")
        section("内框 · 留意近处物品","椅凳、桌子、箱包、瓶子、盆栽等。垃圾桶、纸箱和树木等为区域推测。框线不表示距离。")
        section("楼梯 · 起点和末端","结合横向边缘和图像分类。反光、侧面或遮挡可能导致漏报，末端提示不能确认最后一级。")
        section("只标注 · 不单独提醒","手机、电脑、书本、餐具、信号灯等。照片检测可查看 80 类模型标签和部分区域推测，不能判断信号灯颜色或是否能通行。")
        section("使用限制","所有画面只在本机处理。未识别到目标不代表安全，请停步操作并自行观察路况。")
        android.app.AlertDialog.Builder(this).setTitle("识别范围 · 0.5.1")
            .setView(ScrollView(this).apply{addView(body)}).setPositiveButton("知道了",null).show()
    }
    private fun idle(message:String="后置相机未开启"){
        live=false;demo=false;photo=false;token++;pending=false
        frames.scaleType=ImageView.ScaleType.CENTER_CROP;scene.photoRatio=0f
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        handler.removeCallbacksAndMessages(null)
        if(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))handler.postDelayed(refresh,600)
        guardButton.visibility=View.VISIBLE
        guardButton.text="后台守护  ·  切换应用后继续检测"
        for(b in listOf(photoButton,replay)){b.isEnabled=true;b.alpha=1f}
        sensors.unregisterListener(this)
        if(!Guard.running)provider?.unbindAll();provider=null;preview.visibility=View.INVISIBLE
        frames.setImageDrawable(null);status.visibility=View.VISIBLE
        gate.reset();scene.camera=false;scene.demo=false;scene.boxes=emptyList();scene.invalidate()
        guide.visibility=View.VISIBLE;guide.text="识别范围";alarm.visibility=View.GONE
        title.text="出发前，先看路"
        subtitle.text="外框看人车，中框看门墙，内框看脚下。"
        badge.text="提醒设置";badge.isEnabled=true;status.text=message
        primary.text="开启后置相机";primary.background=bg(pine,17)
        replay.text="模拟演示";test.text="测试提醒"
        foot.text=alertName()+"   ·   画面仅在本机处理"
    }
    private val clearAlarm=Runnable{alarm.visibility=View.GONE}
    private fun warn(kind:String){
        val route=prefs.getBoolean(Feedback.FRONT_NOTIFICATION,false)
        val output=Feedback.foreground(mode,route){Pulse.send(this,it)}
        val msg=Pulse.receipt(this,false,output.result)
        if(kind=="测试"){
            val hint=if(output.result==Feedback.Result.TEXT_ONLY)"，可在提醒设置切换" else ""
            Toast.makeText(this,msg+hint,Toast.LENGTH_SHORT).show()
        }
        if(!output.banner)return
        alarm.text=kind+" · 请抬头看路"
        alarm.visibility=View.VISIBLE;alarm.announceForAccessibility(alarm.text)
        handler.removeCallbacks(clearAlarm);handler.postDelayed(clearAlarm,1500)
    }
    private fun simulate(stairs:Boolean=false){
        idle();guardButton.visibility=View.GONE;demo=true;scene.demo=true;scene.guide=true;guide.text="隐藏框";guide.visibility=View.VISIBLE
        scene.stairDemo=stairs
        title.text=if(stairs)"楼梯只提示起点与末端" else "人车进入外框时提醒"
        subtitle.text="蓝外框看人车，黄中框看门墙，绿内框看脚下"
        badge.text="模拟演示";badge.isEnabled=false;primary.text="结束演示";replay.text="重新演示"
        var i=0
        var cues=0
        val id=token
        fun tick(){
            if(token!=id)return
            if(stairs){
                val visible=i in 8..85
                scene.shift=if(visible)(i-7)/79f else 0f
                scene.boxes=if(visible)listOf(Box("steps",.23f,.3f,.77f,.88f)) else emptyList()
                val cue=gate.step(i*100L,scene.boxes)
                if(cue!=null){cues++;warn(cue.message)}
                status.text=when{
                    cues==2->"模拟 · 楼梯末端"
                    gate.onStairs->"模拟 · 楼梯中"
                    else->"模拟 · 接近楼梯"
                }
                foot.text="已提醒 $cues 次  ·  预设轨迹，不调用相机"
                scene.invalidate()
                if(++i<121)handler.postDelayed({tick()},100)
                return
            }
            val x=1.08f-.58f*((i-10)/24f).coerceIn(0f,1f)
            scene.shift=x
            val b=Box("bicycle",x-.115f,.78f-32f/255,x+.115f,.78f+16f/255)
            scene.boxes=listOf(b);scene.invalidate()
            val hit=gate.step(100L*i,listOf(b))
            if(hit!=null)warn("模拟")
            status.text=if(!b.inLane)"外框外 · 等待" else "已进入外框"
            foot.text=when {
                !b.inLane->"模拟演示，不调用摄像头"
                else->"同一目标触发后，5 秒内不重复提醒"
            }
            i++
            if(i<48)handler.postDelayed({tick()},100)
        }
        tick()
    }
    private fun alertName()=when{
        !Pulse.available(this) -> "仅文字（无振动器）"
        mode==2 -> "仅振动 · 双振"
        mode==1 -> "仅文字"
        else -> "双振和文字"
    }

    private fun options(){
        if(live || demo || photo)return
        val has=Pulse.available(this)
        val box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(22),0,dp(22),dp(6))}
        box.addView(label("前台提醒",15,pine,true))
        val choices=arrayOf("双振和文字","仅文字","仅振动")
        val group=RadioGroup(this)
        for(i in choices.indices){
            group.addView(RadioButton(this).apply{
                id=100+i;text=choices[i];isEnabled=has || i==Feedback.TEXT
            },lp(wide,dp(40)))
        }
        group.check(100+if(has)mode else Feedback.TEXT)
        group.setOnCheckedChangeListener{_,id->
            if(id !in 100..102)return@setOnCheckedChangeListener
            mode=id-100
            prefs.edit().putInt("alert",mode).apply()
            foot.text=alertName()+"   ·   画面仅在本机处理"
        }
        box.addView(group)
        box.addView(label("前台振动方式",15,pine,true).apply{setPadding(0,dp(6),0,0)})
        val routes=RadioGroup(this).apply{orientation=RadioGroup.HORIZONTAL}
        for(i in 0..1)routes.addView(RadioButton(this).apply{
            id=110+i;text=if(i==0)"普通双振" else "通知双振";isEnabled=has;textSize=14f
        },lp(0,dp(42),1f))
        if(has)routes.check(if(prefs.getBoolean(Feedback.FRONT_NOTIFICATION,false))111 else 110)
        routes.setOnCheckedChangeListener{_,id->
            if(id in 110..111)prefs.edit().putBoolean(Feedback.FRONT_NOTIFICATION,id==111).apply()
        }
        box.addView(routes)
        val hint=label(if(has)"试振不会改设置。选中有震感的方式，再点「测试当前方式」。"
            else "系统未报告振动器，将保留文字提醒。",13)
        box.addView(hint)
        val report=label(Pulse.report(this),13,pine).apply{setPadding(0,dp(8),0,dp(5))}
        settingsReport=report
        val row=LinearLayout(this)
        for(notify in listOf(false,true)){
            row.addView(button(if(notify)"试通知双振" else "试普通双振"){
                val sent=Pulse.send(this,notify)
                val method=if(notify)"通知双振" else "普通双振"
                hint.text=if(sent)"已请求$method。若感到振动，请在上方选中它。" else "振动请求失败，请检查系统设置。"
                updateReport()
            }.apply{isEnabled=has;if(!has)alpha=.45f},lp(0,dp(42),1f).apply{if(!notify)rightMargin=dp(6)})
        }
        box.addView(row,lp().apply{topMargin=dp(8)})
        box.addView(report)
        box.addView(label("后台守护使用通知振动。静音或勿扰时，系统可能限制连续提醒。",13))
        box.addView(button("系统声音与振动"){
            runCatching{startActivity(Intent(Settings.ACTION_SOUND_SETTINGS))}
                .onFailure{Toast.makeText(this,"请打开系统的声音与振动设置",Toast.LENGTH_LONG).show()}
        },lp(wide,dp(42)).apply{topMargin=dp(6)})
        box.addView(button("检查障碍弹窗通知"){
            runCatching{startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE,packageName).putExtra(Settings.EXTRA_CHANNEL_ID,Guard.ALERT))}
                .onFailure{Toast.makeText(this,"请打开行安的通知设置",Toast.LENGTH_LONG).show()}
        },lp(wide,dp(42)).apply{topMargin=dp(6)})
        android.app.AlertDialog.Builder(this).setTitle("提醒设置")
            .setView(ScrollView(this).apply{addView(box)})
            .setOnDismissListener{settingsReport=null}.setNegativeButton("完成",null)
            .setPositiveButton("测试当前方式"){_,_->warn("测试")}.show()
    }
    private fun readPhoto(uri:android.net.Uri){
        idle();guardButton.visibility=View.GONE;photo=true;guide.visibility=View.GONE
        val id=token
        scene.camera=true;scene.guide=true;scene.invalidate()
        frames.scaleType=ImageView.ScaleType.FIT_CENTER
        title.text="照片检测";subtitle.text="仅标注图片内容，不触发步行提醒。"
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
                val boxes=model.detect(copy,SystemClock.elapsedRealtime(),photo=true)
                runOnUiThread{if(id==token){
                    scene.boxes=boxes;scene.invalidate()
                    title.text="识别结果 · "+boxes.size+" 项"
                    val active=boxes.count{it.inLane}
                    badge.text="照片检测"
                    subtitle.text=if(boxes.isEmpty()) "未检出目标，仍需留意路况。" else
                        boxes.groupingBy{it.name}.eachCount().entries.joinToString("  ",limit=4,truncated="…"){it.key+" "+it.value}+"  ·  提醒区内 "+active
                    foot.text=if(boxes.any{it.kind=="steps"})"疑似台阶仅供参考，不能判断能否通行" else "虚线为分区，区域推测不代表精确位置"
                }}
            }catch(e:Throwable){
                runOnUiThread{if(id==token)idle("无法读取图片，请重选")}
            }
        }
    }
    private fun begin(){
        idle();guardButton.visibility=View.GONE;live=true;scene.camera=true;scene.guide=true;scene.invalidate()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        count=0;flatSince=0;darkSince=0;lastUI=SystemClock.elapsedRealtime()
        scene.guide=true;guide.visibility=View.VISIBLE;guide.text="隐藏框";preview.visibility=View.VISIBLE
        title.text="前方检测";subtitle.text="蓝外框看人车，黄中框看门墙，绿内框看脚下"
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
        gate.pause();scene.boxes=emptyList();scene.invalidate()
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
            dim -> { gate.pause();return }
        }
        scene.boxes=found;scene.invalidate()
        val hit=gate.step(now,found)
        if(hit!=null){count++;warn(hit.message)}
        val inside=found.firstOrNull{it.inLane}
        status.text=when {
            inside!=null -> inside.zone.title+" · "+inside.name
            gate.onStairs -> "楼梯观察中"
            found.isNotEmpty() -> (if(found.first().relevant)"未入框 · " else "仅标注 · ")+found.first().name
            else -> "检测中"
        }
        foot.text="识别 "+found.size+" 个目标    ·    提醒 "+count+" 次    ·    "+(now-time)+" ms"
    }
    override fun onSensorChanged(event:SensorEvent){
        if(!live)return
        gate.motion(SystemClock.elapsedRealtime(),acceleration(event.values))
            if(abs(event.values[2])>9.2f){
            if(flatSince==0L)flatSince=SystemClock.elapsedRealtime()
        } else flatSince=0
    }
    override fun onAccuracyChanged(sensor:Sensor?,accuracy:Int){}
}
