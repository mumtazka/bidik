package dev.bidik.camera
import androidx.core.graphics.createBitmap

import android.content.Context
import android.graphics.*
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlin.math.*

// Index order is part of the v1 recipe format. Values use integral percentages.
internal data class EditRecipe(val look:Int=0,val frame:Int=0,val tools:List<Int> = listOf(100)+List(11){0}){
 fun encode()=(listOf(1,look,frame)+tools).joinToString(",")
 companion object{
  fun decode(data:String?):EditRecipe=runCatching{
   val a=requireNotNull(data).split(',').map(String::toInt)
   require(a.size==15 && a[0]==1 && a[1] in 0..5 && a[2] in 0..6)
   require(a[3] in 0..100 && a.slice(4..10).all{it in -100..100} && a.drop(11).all{it in 0..100})
   EditRecipe(a[1],a[2],a.drop(3))
  }.getOrDefault(EditRecipe())
 }
}

internal data class FrameInfo(val details:String="",val date:String=""){
 companion object{
  fun read(context:Context,source:Uri)=runCatching{
   context.contentResolver.openInputStream(source).use{stream->
    val exif=ExifInterface(requireNotNull(stream))
    val parts=mutableListOf<String>()
    exif.getAttribute(ExifInterface.TAG_MODEL)?.trim()?.takeIf{it.isNotEmpty()}?.let{parts.add(it.take(30))}
    fun number(tag:String)=exif.getAttributeDouble(tag,0.0).takeIf{it.isFinite()&&it>0}
    number(ExifInterface.TAG_FOCAL_LENGTH)?.let{parts.add("${it}mm")}
    number(ExifInterface.TAG_F_NUMBER)?.let{parts.add("ƒ/$it")}
    number(ExifInterface.TAG_EXPOSURE_TIME)?.let{parts.add(if(it<.5)"1/${(1/it).roundToInt()}s" else "${it}s")}
    number(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let{parts.add("ISO ${it.toInt()}")}
    val date=exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)?.take(10)?.takeIf{
     it.matches(Regex("[12][0-9]{3}:[01][0-9]:[0-3][0-9]"))
    }?.replace(':','.')?:""
    FrameInfo(parts.joinToString("   ·   "),date)
   }
  }.getOrDefault(FrameInfo())
 }
}

internal object EditorRender {
 private val linear=DoubleArray(256){
  val v=it/255.0
  if(v<=.04045)v/12.92 else ((v+.055)/1.055).pow(2.4)
 }
 private fun srgb(v:Double)=if(v<=.0031308)v*12.92 else 1.055*v.pow(1/2.4)-.055

 // Build an independent channel LUT for each render, including the linear exposure step.
 private fun lut(e:EditRecipe,c:Int):IntArray{
  val p=e.tools
  val gain=2.0.pow(p[1]/50.0)
  val mix=p[0]*.01
  val warm=(1-c)*p[6]*.0008+(if(c==1)-1 else 1)*p[7]*.0005
  return IntArray(256){i->
   val v=srgb(linear[i]*gain)
   val adjusted=(v-.5)*(1+p[2]*.007)+.5+warm+
     p[3]*.002*v*v+p[4]*.002*(1-v)*(1-v)+p[8]*.0015*(1-v)
   val look=when(e.look){
    1->adjusted*1.05-.025+(c-1)*.054*(1-v)
    2->adjusted*1.08-.027+(1-c)*.095
    3->adjusted*.86+.085-c*.009
    5->adjusted+(1-c)*.063
    else->adjusted
   }
   ((adjusted+(look-adjusted)*mix)*255).roundToInt().coerceIn(0,255)
  }
 }

 // Preview copies its immutable source. Export owns the decoded bitmap and
 // processes rows in place so no full-image pixel array is needed.
 fun render(source:Bitmap,e:EditRecipe,info:FrameInfo,consume:Boolean=false):Bitmap{
  val w=source.width
  val h=source.height
  val image=if(consume && source.isMutable && source.config==Bitmap.Config.ARGB_8888)source
            else source.copy(Bitmap.Config.ARGB_8888,true)
  if(consume && source!==image)source.recycle()
  val red=lut(e,0)
  val green=lut(e,1)
  val blue=lut(e,2)
  val row=IntArray(w)
  val sat=((100+e.tools[5])*(if(e.look==4)100-e.tools[0] else 100)/100)
  val vignette=e.tools[9]*.0045f
  val grain=e.tools[10]
  val leak=e.tools[11]
  val xs=FloatArray(w){((it+.5f)*2/w-1).let{x->x*x}}
  val glow=IntArray(w){(leak*(1f-it.toFloat()/w).pow(6)).roundToInt()}
  for(y in 0 until h){
   image.getPixels(row,0,w,0,y,w,1)
   val dy=(y+.5f)*2/h-1
   for(x in row.indices){
    val px=row[x]
    val r=red[(px ushr 16) and 255]
    val g=green[(px ushr 8) and 255]
    val b=blue[px and 255]
    val l=(54*r+183*g+19*b) shr 8
    val seed=(x*73856093 xor y*19349663)*83492791
    val n=((seed ushr 24)-128)*grain/360
    val gain=1f-vignette*(xs[x]+dy*dy)
    val rr=(((r-l)*sat/100+l)*gain+n+glow[x]).roundToInt().coerceIn(0,255)
    val gg=(((g-l)*sat/100+l)*gain+n+glow[x]/3).roundToInt().coerceIn(0,255)
    val bb=(((b-l)*sat/100+l)*gain+n).roundToInt().coerceIn(0,255)
    row[x]=Color.rgb(rr,gg,bb)
   }
   image.setPixels(row,0,w,0,y,w,1)
  }
  if(e.frame==0)return image
  val pad=max(1,min(w,h)/22)
  val caption=when(e.frame){5->info.details;6->info.date;else->""}
  val output=createBitmap(w+2*pad,h+pad*if(caption.isEmpty())2 else 3,Bitmap.Config.ARGB_8888)
  val canvas=Canvas(output)
  canvas.drawColor(when(e.frame){2,4->Color.BLACK;3->0xffeee4cf.toInt();else->Color.WHITE})
  canvas.drawBitmap(image,null,Rect(pad,pad,w+pad,h+pad),null)
  image.recycle()
  val pen=Paint(Paint.ANTI_ALIAS_FLAG)
  if(e.frame==4){
   pen.color=0xffd7be87.toInt()
   for(x in pad until w+pad step pad){
    for(y in listOf(0,h+pad))canvas.drawRoundRect(x.toFloat(),y+.3f*pad,x+.54f*pad,y+.7f*pad,pad*.08f,pad*.08f,pen)
   }
  }
  if(caption.isNotEmpty()){
   pen.textSize=pad*.62f
   pen.textSize*=min(1f,w/pen.measureText(caption))
   pen.textAlign=Paint.Align.CENTER
   canvas.drawText(caption,output.width/2f,h+2.15f*pad,pen)
  }
  return output
 }
}
