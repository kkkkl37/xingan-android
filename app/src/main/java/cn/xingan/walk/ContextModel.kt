package cn.xingan.walk

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.imageclassifier.ImageClassifier

/** Classify a region, never imply that a class score is a bounding box. */
class ContextModel(context:Context):AutoCloseable {
    private val classifier=ImageClassifier.createFromOptions(context,
        ImageClassifier.ImageClassifierOptions.builder().setBaseOptions(BaseOptions.builder()
            .setModelAssetPath("efficientnet_lite0.tflite").build()).setMaxResults(5).build())
    private val names=mapOf("bucket" to "bucket","pot" to "potted plant","vase" to "vase",
        "folding chair" to "seat","rocking chair" to "seat","park bench" to "seat",
        "stone wall" to "wall","sliding door" to "door")
    private fun classify(bitmap:Bitmap,box:Box):List<Pair<String,Float>> {
        val w=bitmap.width;val h=bitmap.height
        val l=(box.l*w).toInt().coerceIn(0,w-1);val t=(box.t*h).toInt().coerceIn(0,h-1)
        val crop=Bitmap.createBitmap(bitmap,l,t,((box.r*w).toInt()-l).coerceAtLeast(1),
            ((box.b*h).toInt()-t).coerceAtLeast(1))
        // An MPImage can release its input bitmap. Do not share the preview.
        val image=BitmapImageBuilder(if(crop===bitmap)bitmap.copy(Bitmap.Config.ARGB_8888,false) else crop).build()
        return try{
            classifier.classify(image).classificationResult().classifications().first().categories()
                .map{it.categoryName() to it.score()}
        }finally{image.close()}
    }
    fun refine(bitmap:Bitmap,g:IntArray,raw:List<Box>,photo:Boolean):List<Box> {
        val stairs=raw.any{it.kind=="steps"}
        val region=Box("scan",.15f,.23f,.85f,.94f)
        val regions=if(photo) listOf(region,Box("scan",0f,0f,1f,1f)) else listOf(region)
        val scores=regions.map{it to classify(bitmap,it)}
        val banister=scores.any{(_,p)->p.any{it.first=="bannister" && it.second>=.16f}}
        val out=mutableListOf<Box>()
        for(box in raw.sortedByDescending{it.score}){
            if(box.family=="seat" && (banister || Structure.rail(box,g,stairs)))continue
            if(box.family in listOf("seat","container") && out.any{it.family==box.family && it.iou(box)>.45f})continue
            out+=box
        }
        val candidate=scores.mapNotNull{(roi,p)->
            val (label,confidence)=p.firstOrNull()?:return@mapNotNull null
            val name=names[label]?:return@mapNotNull null
            if(confidence < (if(name=="seat") .47f else .34f))return@mapNotNull null
            if(name=="seat" && (banister || stairs))return@mapNotNull null
            roi.copy(kind=name,score=confidence,regional=true)
        }.maxByOrNull{it.score}
        if(candidate!=null && out.none{it.family==candidate.family} &&
            (candidate.family!="facade" || !stairs))out+=candidate
        if(out.none{it.inLane || it.kind=="steps"} && !banister){
            (Structure.curb(g)?:Structure.facade(g))?.let{out+=it}
        }
        return out
    }
    override fun close()=classifier.close()
}
