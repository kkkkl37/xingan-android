package cn.xingan.walk

import android.app.Activity
import android.app.Instrumentation
import android.graphics.BitmapFactory
import android.os.Bundle

// Test-only photos (not shipped): bus.jpg with people, bike.jpg with a bicycle.
class InferenceCheck: Instrumentation() {
    override fun onCreate(args:Bundle?) { super.onCreate(args);start() }
    override fun onStart(){
        val result=Bundle()
        try{
            Vision(targetContext).use { v ->
                for((file,kind,t) in listOf(Triple("bus.jpg","person",100L),Triple("bike.jpg","bicycle",200L))){
                    val photo=context.assets.open(file).use{BitmapFactory.decodeStream(it)}
                    val out=v.detect(photo,t)
                    result.putString(kind,out.joinToString())
                    check(out.any{it.kind==kind}) { "No $kind detected" }
                    val gate=Gate()
                    val selected=out.filter{it.kind==kind}
                    val alert=(1..5).map{gate.step(it*100L,selected)}.count{it!=null}
                    check(alert==(if(selected.any{it.inLane}) 1 else 0))
                    result.putInt(kind+"Alerts",alert)
                }
            }
            finish(Activity.RESULT_OK,result)
        }catch(e:Throwable){
            result.putString("problem",e.stackTraceToString().take(1000))
            finish(Activity.RESULT_CANCELED,result)
        }
    }
}
