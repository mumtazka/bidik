package dev.bidik.camera
import android.content.Context
import android.graphics.*
import android.view.View

internal class Overlay(c:Context):View(c){
 var grid=false
 var box:FloatArray?=null
 var quad:FloatArray?=null
 private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE}
 private val path=Path()
 override fun onDraw(canvas:Canvas){
  val w=width.toFloat();val h=height.toFloat()
  val dp=resources.displayMetrics.density
  paint.strokeWidth=dp;paint.color=0x66ffffff
  if(grid)for(i in 1..2){canvas.drawLine(i*w/3,0f,i*w/3,h,paint);canvas.drawLine(0f,i*h/3,w,i*h/3,paint)}
  val p=quad?:box?.let{floatArrayOf(it[0],it[1],it[2],it[1],it[2],it[3],it[0],it[3])}?:return
  path.reset()
  for(i in 0..6 step 2)if(i==0)path.moveTo(p[i]*w,p[i+1]*h) else path.lineTo(p[i]*w,p[i+1]*h)
  path.close()
  for(shadow in listOf(true,false)){
   paint.color=if(shadow)0xb0000000.toInt() else 0xffc4f579.toInt()
   paint.strokeWidth=dp*if(shadow)4 else 2
   canvas.drawPath(path,paint)
   canvas.drawCircle(w/2,h/2,6*dp,paint)
   for(i in 0..6 step 2)canvas.drawCircle(p[i]*w,p[i+1]*h,4*dp,paint)
  }
 }
}
