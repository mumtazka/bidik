package dev.bidik.camera

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class EditorExportTest {
 private val context=InstrumentationRegistry.getInstrumentation().targetContext
 private fun chart()=Bitmap.createBitmap(360,240,Bitmap.Config.ARGB_8888).apply{
  eraseColor(Color.rgb(24,109,183))
  for(i in 0 until 128)setPixel(i,0,Color.rgb(i,15,255-i))
 }

 @Test fun looksAndFramesUseSourceAndPreservePixels(){
  val source=chart()
  val original=chart()
  val info=FrameInfo("35mm","2025.01.01")
  assertTrue(source.sameAs(EditorRender.render(source,EditRecipe(),info)))
  for(i in 1..5){
   val result=EditorRender.render(source,EditRecipe(look=i),info)
   assertFalse(source.sameAs(result))
   if(i==4){
    val pixel=result.getPixel(40,40)
    assertEquals(Color.red(pixel),Color.green(pixel))
    assertEquals(Color.green(pixel),Color.blue(pixel))
   }
  }
  for(i in 1..6){
   val result=EditorRender.render(source,EditRecipe(frame=i),info)
   assertTrue(result.width>source.width&&result.height>source.height)
   val pad=(result.width-source.width)/2
   assertEquals(source.getPixel(17,0),result.getPixel(17+pad,pad))
  }
  assertTrue(source.sameAs(original))
 }

 @Test fun matchingResolutionPreviewEqualsExportBeforeCompression(){
  val recipe=EditRecipe(2,3,listOf(75,25,-20,13,30,27,7,6,21,15,30,16))
  val preview=EditorRender.render(chart(),recipe,FrameInfo())
  val output=EditorRender.render(chart(),recipe,FrameInfo(),consume=true)
  assertTrue(preview.sameAs(output))
 }

 @Test fun rotateOnceAndPublishFullResolutionCopy(){
  val file=File.createTempFile("editor-test",".jpg",context.cacheDir)
  try{
   file.outputStream().use{assertTrue(chart().compress(Bitmap.CompressFormat.JPEG,96,it))}
   ExifInterface(file).apply{
    setAttribute(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_ROTATE_90.toString())
    saveAttributes()
   }
   val original=file.readBytes()
   val input=requireNotNull(Photos.read(context,Uri.fromFile(file),Int.MAX_VALUE))
   assertEquals(240,input.width)
   assertEquals(360,input.height)
   val edited=EditorRender.render(input,EditRecipe(look=4),FrameInfo(),consume=true)
   val copy=Photos.saveCopy(context,edited)
   try{
    val output=requireNotNull(Photos.read(context,copy,Int.MAX_VALUE))
    assertEquals(240,output.width)
    assertEquals(360,output.height)
    val pixel=output.getPixel(40,40)
    assertTrue(kotlin.math.abs(Color.red(pixel)-Color.blue(pixel))<=3)
    assertArrayEquals(original,file.readBytes())
   }finally{context.contentResolver.delete(copy,null,null)}
  }finally{file.delete()}
 }
}
