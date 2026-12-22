package dev.bidik.camera

import android.graphics.PointF
import android.view.*
import androidx.camera.core.*
import androidx.camera.view.PreviewView
import kotlin.math.*

internal class Touch(
 private val view:PreviewView,private val overlay:Overlay,private val ui:CameraUi,
 private val camera:()->Camera?,private val cancel:()->Unit,
 private val manual:(FloatArray)->Unit,private val zoom:(Float)->Unit
):View.OnTouchListener {
 private var origin=PointF()
 private var original:FrameBox?=null
 private var handle=false
 private var drawing=false
 private var changed=false
 private var pinched=false
 private val minSize get()=if(ui.high==ui.low).18f else max(.08f,ui.zoom/ui.high)
 private val radius=26*view.resources.displayMetrics.density
 private var held=false
 private val hold=Runnable { held=true;begin(origin.x,origin.y) }
 fun adjust(dx:Float,dy:Float,scale:Float):Boolean{
  val r=overlay.box?:return false
  display(FrameBox((r[0]+r[2])/2+dx,(r[1]+r[3])/2+dy,(r[2]-r[0])*scale))
  return true
 }
 private fun display(box:FrameBox){
  overlay.box=box.fit(minSize).bounds()
  overlay.invalidate()
  ui.active=true
  ui.status=R.string.adjust
 }
 fun begin(x:Float=.5f,y:Float=.5f){
  cancel()
  if(minSize>.995f){ui.status=R.string.limit;return}
  original=FrameBox(x,y,.45f).fit(minSize)
  handle=false;drawing=false
  display(requireNotNull(original))
 }
 private val scale=ScaleGestureDetector(view.context,object:ScaleGestureDetector.SimpleOnScaleGestureListener(){
  override fun onScale(d:ScaleGestureDetector):Boolean{
   val box=overlay.box
   if(box!=null){
    changed=true
    display(FrameBox((box[0]+box[2])/2,(box[1]+box[3])/2,(box[2]-box[0])*d.scaleFactor))
   }else zoom(ui.zoom*d.scaleFactor)
   return true
  }
 })
 override fun onTouch(v:View,e:MotionEvent):Boolean{
  val x=e.x/v.width
  val y=e.y/v.height
  if(e.pointerCount>1){pinched=true;view.removeCallbacks(hold)}
  scale.onTouchEvent(e)
  when(e.actionMasked){
   MotionEvent.ACTION_DOWN->{
    held=false;drawing=false;origin=PointF(x,y);changed=false;pinched=false;original=null
    val r=overlay.box?:overlay.quad?.let{floatArrayOf(it[0],it[1],it[4],it[5])}
    if(r!=null){
     handle=hypot((x-r[2])*v.width,(y-r[3])*v.height)<radius
     if(handle||x in r[0]..r[2]&&y in r[1]..r[3]){
      original=FrameBox((r[0]+r[2])/2,(r[1]+r[3])/2,r[2]-r[0]).fit(minSize)
      cancel()
      display(requireNotNull(original))
     }
    }
    drawing=original==null && overlay.box!=null
    if(original==null&&!drawing)view.postDelayed(hold,280)
   }
   MotionEvent.ACTION_MOVE->if(!pinched){
    val dx=x-origin.x;val dy=y-origin.y
    if(hypot(dx*v.width,dy*v.height)>radius/5){
     view.removeCallbacks(hold)
     changed=true
     if(drawing)display(drawnFrame(origin.x,origin.y,x,y,minSize))
     original?.let{display(if(handle)it.resize(x,y,minSize) else it.copy(x=it.x+dx,y=it.y+dy))}
    }
   }
   MotionEvent.ACTION_CANCEL->{view.removeCallbacks(hold);if(overlay.box!=null)cancel()}
   MotionEvent.ACTION_UP->{
    view.removeCallbacks(hold)
    val box=overlay.box
    if(box!=null&&(changed||(!held&&original!=null)))manual(box)
    else if(!changed&&!pinched&&original==null){
     val point=view.meteringPointFactory.createPoint(e.x,e.y)
     camera()?.cameraControl?.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
     overlay.focusAt(PointF(e.x,e.y))
     v.performClick()
    }
   }
  }
  return true
 }
 fun dispose(){view.removeCallbacks(hold)}
}
