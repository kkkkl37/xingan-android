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
            .setModelAssetPath("efficientnet_lite0.tflite").build()).setMaxResults(24).build())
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
        val edges=raw.firstOrNull{it.kind=="steps"}
        val region=Box("scan",.15f,.23f,.85f,.94f)
        val center=classify(bitmap,region)
        val scores=mutableListOf(region to center)
        // Reuse scene features. Most live frames only need one classification.
        if(photo || edges!=null || Campus.custom(center,"stairs")>=.27f){
            val full=Box("scan",0f,0f,1f,1f)
            scores+=full to classify(bitmap,full)
        }
        val banister=scores.any{(_,p)->Review.railScore(p)>=.085f}
        val objects=raw.filterNot{it.kind=="steps"}
        val cue=Campus.stairCue(g,edges,center,scores.getOrNull(1)?.second.orEmpty())
        val confirmed=Campus.merge(objects,cue)
        val stairs=confirmed.any{it.kind=="steps"}
        val closeObject=Campus.conflict(center) || raw.any{Campus.obscures(it) &&
            it.r-it.l>.32f && it.b-it.t>.23f && (it.l+it.r)/2 in .23f.. .77f}
        val out=mutableListOf<Box>()
        // Bound per-frame review work. Unreviewed cats remain generic.
        var budget=if(photo)12 else 3
        var rejected=false
        for(proposal in confirmed.sortedByDescending{it.score}){
            if(proposal.family=="container" && proposal.score<.56f &&
                (closeObject || stairs || banister || Campus.weakContainer(center)))continue
            val box=if(proposal.family=="seat" || proposal.kind=="cat"){
                val dx=(proposal.r-proposal.l)*.11f
                val dy=(proposal.b-proposal.t)*.11f
                val crop=proposal.copy(l=maxOf(0f,proposal.l-dx),r=minOf(1f,proposal.r+dx),
                    t=maxOf(0f,proposal.t-dy),b=minOf(1f,proposal.b+dy))
                val local=if(budget-- > 0)classify(bitmap,crop) else emptyList()
                val rail=Structure.rail(proposal.copy(kind="chair"),g,stairs) || Review.handrail(proposal,g)
                val reviewed=Review.review(proposal,local,rail,stairs,banister)
                if(reviewed==null){rejected=true;continue}
                reviewed
            }else proposal
            if(box.family in listOf("seat","container") && out.any{it.family==box.family && it.iou(box)>.45f})continue
            out+=box
        }
        val candidate=(if(photo)scores else scores.take(1)).mapNotNull{(roi,p)->
            val c=Campus.regional(roi,p)?:return@mapNotNull null
            if(c.family=="seat" && (banister || stairs || rejected || Review.handrail(roi,g)))return@mapNotNull null
            if(c.relevant && ((closeObject && c.kind!="fence") || stairs))return@mapNotNull null
            if(c.relevant && out.any{it.inLane} && (c.family=="seat" || c.family=="container" || c.score<.68f))return@mapNotNull null
            if(!Campus.unique(c,out))return@mapNotNull null
            c
        }.maxByOrNull{it.score}
        if(candidate!=null)out+=candidate
        if(out.none{it.inLane || it.kind=="steps" || it.kind in setOf("traffic light","stop sign","sign","cover","rail")} &&
            !banister && !closeObject && edges==null){
            (Structure.curb(g)?:Structure.facade(g))?.let{out+=it}
        }
        return Campus.tidy(out,photo)
    }
    override fun close()=classifier.close()
}
