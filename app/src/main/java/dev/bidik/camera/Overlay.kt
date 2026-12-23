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
 private var recovering=false
 private var recoveryAt=0L
 private var lockedAt=0L
 private var fromQuad:FloatArray?=null
 private var motionAt=0L
 private var motionDuration=0f
 private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND}
 private val path=Path()
 private val dp=resources.displayMetrics.density
 private val dashes=DashPathEffect(floatArrayOf(4*dp,5*dp),0f)
 private val rounded=CornerPathEffect(9*dp)
 private fun displayed(now:Long):FloatArray?{
  val target=quad?:return null
  val from=fromQuad?:return target
  if(motionDuration<=0f)return target
  val t=((now-motionAt)/motionDuration).coerceIn(0f,1f)
  val eased=1f-(1f-t)*(1f-t)*(1f-t)
  if(t<1f)postInvalidateOnAnimation()
  return FloatArray(8){from[it]+(target[it]-from[it])*eased}
 }
 fun update(raw:FloatArray?,state:Int){
  val now=android.os.SystemClock.uptimeMillis()
  val old=displayed(now)
  val safe=raw?.takeIf{it.size==8&&it.all{v->v.isFinite()&&v in -4f..5f}}
  val animate=android.animation.ValueAnimator.areAnimatorsEnabled()
  if(old==null&&safe!=null)lockedAt=if(animate)now else now-180
  // Ready is emitted only by the tracker. Zooming is alignment, not capture success.
  ready=state==R.string.ready
  recovering=false
  if(safe==null||old==null||!animate||state==R.string.ready){fromQuad=null;motionDuration=0f}
  else{
   val distance=safe.indices.maxOf{abs(safe[it]-old[it])}
   fromQuad=old;motionAt=now;motionDuration=if(distance>.05f)36f else 86f
  }
  quad=safe
  invalidate()
 }
 fun recover(){
  if(recovering)return
  val now=android.os.SystemClock.uptimeMillis()
  quad=displayed(now);fromQuad=null;motionDuration=0f
  ready=false;recovering=true;recoveryAt=now;invalidate()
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
  val p=displayed(android.os.SystemClock.uptimeMillis())?:box?.let{floatArrayOf(it[0],it[1],it[2],it[1],it[2],it[3],it[0],it[3])}?:return
  val progress=((android.os.SystemClock.uptimeMillis()-lockedAt)/180f).coerceIn(0f,1f)
  if(progress<1f)postInvalidateOnAnimation()
  val recoveryAge=android.os.SystemClock.uptimeMillis()-recoveryAt
  if(recovering&&recoveryAge>=420)return
  if(recovering)postInvalidateOnAnimation()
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
  if(quad!=null)paint.alpha=if(recovering)(135*(1f-recoveryAge/420f)).toInt().coerceIn(0,135) else (progress*255).toInt()
  canvas.drawPath(path,paint)
  paint.pathEffect=null
  if(recovering){paint.clearShadowLayer();return}
  if(box!=null){
   paint.style=Paint.Style.FILL
   canvas.drawCircle(p[4]*w,p[5]*h,6*dp,paint)
   paint.style=Paint.Style.STROKE
  }else{
   paint.pathEffect=dashes
   paint.strokeWidth=dp*1.3f
   canvas.drawLine(x,y,x+(w/2-x)*progress,y+(h/2-y)*progress,paint)
   paint.pathEffect=null
   canvas.drawCircle(x,y,if(ready)3.5f*dp else 2*dp,paint)
   paint.strokeWidth=dp*2
   canvas.drawLine(w/2-7*dp,h/2,w/2+7*dp,h/2,paint)
   canvas.drawLine(w/2,h/2-7*dp,w/2,h/2+7*dp,paint)
  }
  paint.clearShadowLayer()
 }
}
