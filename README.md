# 行安 Android Demo

面向 Android 8.0 及以上设备的离线视觉原型。请在安全处停步操作。相机只能分析镜头所见，可能漏报、误报或延迟，不能用于判断能否通行。

[下载签名 APK](https://github.com/kkkkl37/xingan-android/releases/latest)

## 使用

- **开启后置相机**打开前台预览。切到其他应用即停止预览。
- **后台守护**须在行安界面主动开启。允许相机和通知后，可切换应用。守护在通知栏显示运行或暂停状态，点“停止守护”或锁屏结束。若其他应用使用相机，服务可能停止。
- **跨应用提示**默认使用高重要性通知。允许系统横幅与振动，或在守护设置中授予可选的悬浮窗权限。可关闭“点按提醒返回行安”。不会强制切换应用。可在守护设置点“试弹窗”（不打开镜头），或在守护期间点“延时测试”，5 秒内切到桌面即可测试提醒。系统勿扰、振动设置、应用对悬浮窗的限制及省电策略都可能影响体验。
- **照片检测**通过系统选图器读取单张照片，不触发警报。**模拟演示**使用预设轨迹，不开相机。首页提醒设置只控制前台反馈。

## 检测范围

使用 CameraX 与 MediaPipe 在设备上运行 EfficientDet-Lite0。接受行人、自行车、汽车、摩托车、公交车、卡车、猫、狗、椅子、长椅、行李箱和消防栓 12 类检测结果。模型得分门槛为 0.50。

疑似台阶是独立的实验性图像规则，依靠多条近似平行、间距相近的横向边缘。条纹、路面标线或栏杆可能造成误报。单级台阶、下行楼梯、斜视、低照度和遮挡容易漏报。无测距、坑洼识别或导航能力。

连续画面中用目标框底边中点估计位置。同一轨迹最近 800 毫秒至多 5 帧中至少 3 帧在区域内且当前帧在内时触发。同一轨迹冷却 5 秒。后台另限制两次自动提醒至少相隔 3 秒。手机角度、算力和镜头方向都会影响效果。没有警报不表示安全。

不申请网络、定位、录音和全相册访问权限。不上传或保存相机画面。锁屏后需重新手动开启。

## 开发

使用 JDK 17、Android SDK 35、Build Tools 35.0.0 和仓库内的 Gradle Wrapper。配置 ANDROID_HOME 后运行：

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Windows 使用 gradlew.bat。仪器测试需要在本地提供 app/src/androidTest/assets/bus.jpg 与 bike.jpg，仓库不附带样图。发布签名文件不进入版本库。

[模型与示例](https://ai.google.dev/edge/mediapipe/solutions/vision/object_detector) · [Android 相机前台服务](https://developer.android.com/develop/background-work/services/fgs/service-types#camera)
