package dev.bidik.camera
import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.*

internal class Overlay(c:Context):View(c){
 var grid=false
 var box:FloatArray?=null
 var quad:FloatArray?=null
 private var focusedAt=-1000L
 private val focus=PointF()
 fun focusAt(point:PointF){
  focus.set(point)
  focusedAt=android.os.SystemClock.uptimeMillis()
  invalidate()
 }
 private var ready=false
 private var lockedAt=0L
 private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND}
 private val path=Path()
 private val dp=resources.displayMetrics.density
 fun update(raw:FloatArray?,state:Int){
  val old=quad
  if(old==null && raw!=null && android.animation.ValueAnimator.areAnimatorsEnabled())lockedAt=android.os.SystemClock.uptimeMillis()
  ready=state==R.string.ready
  quad=if(old!=null && raw!=null){
   val distance=raw.indices.maxOf{abs(raw[it]-old[it])}
   val gain=(distance*60f).coerceIn(.42f,1f)
   FloatArray(8){old[it]+gain*(raw[it]-old[it])}
  }else raw
  invalidate()
 }
 override fun onDraw(canvas:Canvas){
  val w=width.toFloat();val h=height.toFloat()
  paint.strokeWidth=dp;paint.color=0x66ffffff
  if(grid)for(i in 1..2){canvas.drawLine(i*w/3,0f,i*w/3,h,paint);canvas.drawLine(0f,i*h/3,w,i*h/3,paint)}
  val age=android.os.SystemClock.uptimeMillis()-focusedAt
  if(age<700){
   // Indicates the tap location only. Focus success depends on the camera.
   val shrink=if(android.animation.ValueAnimator.areAnimatorsEnabled())(1f-age/180f).coerceAtLeast(0f) else 0f
   paint.color=Color.WHITE
   paint.alpha=((700-age)*2).coerceIn(0,255).toInt()
   paint.strokeWidth=dp*1.5f
   canvas.drawCircle(focus.x,focus.y,dp*(22+shrink*8),paint)
   postInvalidateOnAnimation()
  }
  val p=quad?:box?.let{floatArrayOf(it[0],it[1],it[2],it[1],it[2],it[3],it[0],it[3])}?:return
  val progress=((android.os.SystemClock.uptimeMillis()-lockedAt)/180f).coerceIn(0f,1f)
  if(progress<1f)postInvalidateOnAnimation()
  path.reset()
  for(i in 0..6 step 2){
   val x=p[i]*w;val y=p[i+1]*h
   for(sign in -1..1 step 2){
    val j=(i+sign*2+8)%8;val u=p[j]*w-x;val v=p[j+1]*h-y
    val t=min(.32f,dp*(25f-9f*progress)/max(1f,hypot(u,v)))
    path.moveTo(x,y);path.lineTo(x+t*u,y+t*v)
   }
  }
  val x=w/2;val y=h/2
  val a=(p[0]+p[4]-1)*x;val b=(p[1]+p[5]-1)*y
  val d=hypot(a,b)
  if(quad!=null && d>.04f*min(x,y)){
   val u=a/d;val v=b/d
   val ex=x+u*29*dp;val ey=y+v*29*dp
   path.moveTo(x+u*11*dp,y+v*11*dp);path.lineTo(ex,ey)
   path.moveTo(ex-(u+v)*6*dp,ey-(v-u)*6*dp);path.lineTo(ex,ey);path.lineTo(ex-(u-v)*6*dp,ey-(v+u)*6*dp)
  }else if(quad!=null && ready){
   path.moveTo(x-4*dp,y);path.lineTo(x-dp,y+3*dp);path.lineTo(x+5*dp,y-3*dp)
  }
  for(layer in 0..1){
   paint.color=if(layer==0)0xbb000000.toInt() else if(quad!=null)0xffc4f579.toInt() else Color.WHITE
   paint.strokeWidth=dp*if(layer==0)3.5f else 1.5f
   canvas.drawPath(path,paint)
   canvas.drawCircle(x,y,dp*if(ready&&quad!=null)10f else 6f,paint)
  }
 }
}
