package cn.xingan.walk

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Color
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector

/** Construct, run and close on the same single-thread executor. CameraX drops old frames. */
class Vision(context:Context): AutoCloseable {
    private val engine=ObjectDetector.createFromOptions(context,
        ObjectDetector.ObjectDetectorOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("efficientdet_lite0.tflite").build())
            .setRunningMode(RunningMode.VIDEO)
            .setScoreThreshold(.5f).setMaxResults(12)
            .setCategoryAllowlist(listOf("person","bicycle")).build())
    fun detect(bmp:Bitmap, time:Long):List<Box> {
        val image=BitmapImageBuilder(bmp).build()
        val w=bmp.width.toFloat();val h=bmp.height.toFloat()
        try {
            return engine.detectForVideo(image,time).detections().mapNotNull{d->
                val cat=d.categories().firstOrNull() ?: return@mapNotNull null
                val b=d.boundingBox()
                Box(cat.categoryName(),(b.left/w).coerceIn(0f,1f),(b.top/h).coerceIn(0f,1f),
                    (b.right/w).coerceIn(0f,1f),(b.bottom/h).coerceIn(0f,1f),cat.score())
            }
        } finally { image.close() }
    }
    override fun close()=engine.close()

    companion object {
        fun upright(frame:ImageProxy):Bitmap {
            val raw=frame.toBitmap()
            val crop=frame.cropRect
            val m=Matrix().apply{postRotate(frame.imageInfo.rotationDegrees.toFloat())}
            val out=Bitmap.createBitmap(raw,crop.left,crop.top,crop.width(),crop.height(),m,true)
            if(out!==raw) raw.recycle()
            return out
        }
        fun dark(b:Bitmap):Boolean {
            var total=0
            for(i in 1..10) for(j in 1..10) {
                val v=b.getPixel(b.width*i/11,b.height*j/11)
                total+=(Color.red(v)*3+Color.green(v)*6+Color.blue(v))/10
            }
            return total<1900
        }
    }
}
