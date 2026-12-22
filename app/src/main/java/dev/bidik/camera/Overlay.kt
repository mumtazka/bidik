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
 private val dashes=DashPathEffect(floatArrayOf(4*dp,5*dp),0f)
 private val rounded=CornerPathEffect(9*dp)
 fun update(raw:FloatArray?,state:Int){
  val old=quad
  if(old==null && raw!=null && android.animation.ValueAnimator.areAnimatorsEnabled())lockedAt=android.os.SystemClock.uptimeMillis()
  ready=state==R.string.ready||state==R.string.zooming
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
  val color=if(ready)0xff46d484.toInt() else 0xffffd337.toInt()
  val x=(p[0]+p[4])*w/2
  val y=(p[1]+p[5])*h/2
  path.reset()
  path.moveTo(p[0]*w,p[1]*h)
  for(i in 2..6 step 2)path.lineTo(p[i]*w,p[i+1]*h)
  path.close()
  paint.color=color
  paint.strokeWidth=dp*1.8f
  paint.pathEffect=rounded
  paint.setShadowLayer(3*dp,0f,dp,0x77000000)
  if(quad!=null)paint.alpha=(progress*255).toInt()
  canvas.drawPath(path,paint)
  paint.pathEffect=null
  if(box!=null){
   paint.style=Paint.Style.FILL
   canvas.drawCircle(p[4]*w,p[5]*h,6*dp,paint)
   paint.style=Paint.Style.STROKE
  }else{
   paint.pathEffect=dashes
   paint.strokeWidth=dp*1.3f
   canvas.drawLine(x,y,x+(w/2-x)*progress,y+(h/2-y)*progress,paint)
   paint.pathEffect=null
   canvas.drawCircle(x,y,2*dp,paint)
   paint.strokeWidth=dp*2
   canvas.drawLine(w/2-7*dp,h/2,w/2+7*dp,h/2,paint)
   canvas.drawLine(w/2,h/2-7*dp,w/2,h/2+7*dp,paint)
  }
  paint.clearShadowLayer()
 }
}
