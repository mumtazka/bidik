package dev.bidik.camera
import androidx.core.content.edit

import android.content.*
import android.graphics.*
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import java.io.*
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

internal object Photos {
 val io=Executors.newSingleThreadExecutor()
 val busy=AtomicBoolean()
 fun capture(context:Context,camera:ImageCapture,done:(Uri?)->Unit){
  if(!busy.compareAndSet(false,true))return
  val name="Bidik-"+UUID.randomUUID().toString()+".jpg"
  val tmp=File(context.cacheDir,name)
  fun finish(uri:Uri?){
   tmp.delete()
   busy.set(false)
   done(uri)
  }
  try {
   camera.takePicture(ImageCapture.OutputFileOptions.Builder(tmp).build(),io,object:ImageCapture.OnImageSavedCallback{
    override fun onError(error:ImageCaptureException)=finish(null)
    override fun onImageSaved(output:ImageCapture.OutputFileResults){
     finish(runCatching {
      require(tmp.length()>0)
      val info=BitmapFactory.Options().apply{inJustDecodeBounds=true;inSampleSize=1}
      BitmapFactory.decodeFile(tmp.path,info)
      require(info.outWidth>0&&info.outHeight>0)
      if(context.packageName.substringAfterLast('.') in setOf("qa","debug","research"))android.util.Log.i("BidikPerf","jpeg=${info.outWidth}x${info.outHeight}")
      val uri=if(Build.VERSION.SDK_INT>=29){
       val resolver=context.contentResolver
       val cv=ContentValues().apply{
        put(MediaStore.Images.Media.DISPLAY_NAME,name)
        put(MediaStore.Images.Media.MIME_TYPE,"image/jpeg")
        put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/Bidik")
        put(MediaStore.Images.Media.IS_PENDING,1)
       }
       val dest=requireNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,cv))
       try{
        requireNotNull(resolver.openOutputStream(dest)).use{out->tmp.inputStream().use{check(it.copyTo(out)==tmp.length())}}
        cv.clear();cv.put(MediaStore.Images.Media.IS_PENDING,0)
        check(resolver.update(dest,cv,null,null)==1)
        dest
       } catch(e:Exception){resolver.delete(dest,null,null);throw e}
      }else{
       val file=File(File(context.filesDir,"photos").apply{mkdirs()},name)
       check(tmp.renameTo(file))
       FileProvider.getUriForFile(context,context.packageName+".photos",file)
      }
      context.getSharedPreferences("camera",0).edit { putString("last",uri.toString()) }
      uri
     }.getOrNull())
    }
   })
  }catch(e:Exception){finish(null)}
 }
 fun read(context:Context,uri:Uri,limit:Int):Bitmap?=runCatching{
  val resolver=context.contentResolver
  val info=BitmapFactory.Options().apply{inJustDecodeBounds=true;inSampleSize=1}
  resolver.openInputStream(uri).use{BitmapFactory.decodeStream(it,null,info)}
  while(maxOf(info.outWidth,info.outHeight)/info.inSampleSize>limit)info.inSampleSize*=2
  info.inJustDecodeBounds=false
  val bitmap=resolver.openInputStream(uri).use{requireNotNull(BitmapFactory.decodeStream(it,null,info))}
  val rotation=resolver.openInputStream(uri).use{ExifInterface(requireNotNull(it)).rotationDegrees}
  Bitmap.createBitmap(bitmap,0,0,bitmap.width,bitmap.height,Matrix().apply{postRotate(rotation.toFloat())},true)
 }.getOrNull()
}
