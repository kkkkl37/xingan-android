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
            .setScoreThreshold(.31f).setMaxResults(12)
            .setCategoryAllowlist(targets.keys.toList()).build())
    private val contextModel=ContextModel(context)
    fun detect(bmp:Bitmap, time:Long, photo:Boolean=false):List<Box> {
        // Average 4x4 samples to suppress texture before estimating step edges.
        val sw=Steps.W*4
        val sh=Steps.H*4
        val small=Bitmap.createScaledBitmap(bmp,sw,sh,true)
        val pixels=IntArray(sw*sh)
        small.getPixels(pixels,0,sw,0,0,sw,sh)
        if(small!==bmp)small.recycle()
        val gray=IntArray(Steps.W*Steps.H)
        for(y in 0 until sh)for(x in 0 until sw){
            val c=pixels[y*sw+x]
            gray[(y/4)*Steps.W+x/4]+=Color.red(c)*3+Color.green(c)*6+Color.blue(c)
        }
        for(i in gray.indices)gray[i]/=160
        val stairs=Steps.find(gray)
        val image=BitmapImageBuilder(bmp).build()
        val w=bmp.width.toFloat();val h=bmp.height.toFloat()
        try {
            val objects=engine.detectForVideo(image,time).detections().mapNotNull{d->
                val cat=d.categories().firstOrNull() ?: return@mapNotNull null
                val b=d.boundingBox()
                Box(cat.categoryName(),(b.left/w).coerceIn(0f,1f),(b.top/h).coerceIn(0f,1f),
                    (b.right/w).coerceIn(0f,1f),(b.bottom/h).coerceIn(0f,1f),cat.score())
            }
            val raw=Steps.merge(objects.filter{it.accepted},stairs)
            return contextModel.refine(bmp,gray,raw,photo)
        } finally { image.close() }
    }
    override fun close(){contextModel.close();engine.close()}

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
