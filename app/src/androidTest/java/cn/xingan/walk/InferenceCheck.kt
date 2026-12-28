package cn.xingan.walk

import android.app.Activity
import android.app.Instrumentation
import android.graphics.BitmapFactory
import android.os.Bundle

// Supply bus.jpg, bike.jpg, optionally probe-*.jpg under androidTest/assets.
// Only test APKs see these inputs. Do not ship them in the application.
class InferenceCheck: Instrumentation() {
    override fun onCreate(args:Bundle?) { super.onCreate(args);start() }
    override fun onStart(){
        val result=Bundle()
        try{
            Vision(targetContext).use { v ->
                val probes=context.assets.list("")!!.filter{it.startsWith("probe-") && it.endsWith(".jpg")}
                val expected=mapOf("bus.jpg" to "person","bike.jpg" to "bicycle")
                for((i,file) in (expected.keys+probes).withIndex()){
                    val photo=context.assets.open(file).use{
                        BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply{
                            inSampleSize=if(file=="probe-side.jpg")4 else 1
                        })!!
                    }
                    val out=v.detect(photo,(i+1)*100L,photo=i>=2)
                    val labels=out.joinToString{it.kind+(if(it.regional)"(roi)" else "")+" "+(it.score*100).toInt()}
                    android.util.Log.i("WalkProbe","$file: $labels")
                    result.putString(file,labels)
                    val kind=expected[file]?:continue
                    check(out.any{it.kind==kind}) { "No $kind detected" }
                    check(file!="bus.jpg" || out.none{it.kind=="steps"})
                    val gate=Gate()
                    val selected=out.filter{it.kind==kind}
                    val alert=(1..5).map{gate.step(it*100L,selected)}.count{it!=null}
                    check(alert==selected.count{it.inLane})
                    result.putInt(kind+"Alerts",alert)
                }
            }
            finish(Activity.RESULT_OK,result)
        }catch(e:Throwable){
            result.putString("problem",e.stackTraceToString().take(1200))
            finish(Activity.RESULT_CANCELED,result)
        }
    }
}
