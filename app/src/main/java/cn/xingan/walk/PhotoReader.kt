package cn.xingan.walk

import android.content.ContentResolver
import android.graphics.*
import android.net.Uri
import androidx.exifinterface.media.ExifInterface

object PhotoReader {
    fun decode(resolver:ContentResolver,uri:Uri):Bitmap {
        require(uri.scheme=="content")
        fun stream()=requireNotNull(resolver.openInputStream(uri))
        val options=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        stream().use{ BitmapFactory.decodeStream(it,null,options) }
        require(options.outWidth>0 && options.outHeight>0)
        while(maxOf(options.outWidth,options.outHeight)/options.inSampleSize.coerceAtLeast(1)>1600){
            options.inSampleSize=options.inSampleSize.coerceAtLeast(1)*2
        }
        val matrix=Matrix()
        runCatching {
            val exif=stream().use{ExifInterface(it)}
            if(exif.isFlipped)matrix.setScale(-1f,1f)
            matrix.postRotate(exif.rotationDegrees.toFloat())
        }
        options.inJustDecodeBounds=false
        options.inPreferredConfig=Bitmap.Config.ARGB_8888
        val decoded=stream().use{ requireNotNull(BitmapFactory.decodeStream(it,null,options)) }
        val upright=Bitmap.createBitmap(decoded,0,0,decoded.width,decoded.height,matrix,true)
        if(decoded!==upright)decoded.recycle()
        return upright
    }
}
