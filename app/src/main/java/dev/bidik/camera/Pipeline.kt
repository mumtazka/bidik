package dev.bidik.camera

import android.graphics.*
import android.os.SystemClock
import androidx.camera.core.ImageProxy
import java.nio.ByteBuffer
import kotlin.math.abs

internal object Native {
 init { System.loadLibrary("frame_jni") }
 external fun luma(buffer:ByteBuffer,meta:IntArray):ByteArray?
 external fun faces(data:ByteArray):Boolean
 external fun detectSubjects(image:ByteArray,w:Int,h:Int):FloatArray?
 external fun candidates(image:ByteArray,w:Int,h:Int,subject:FloatArray,maxScale:Float):FloatArray?
 external fun scan(image:ByteArray,w:Int,h:Int,subject:FloatArray,weights:FloatArray):FloatArray?
 external fun track(reference:ByteArray,previous:ByteArray,current:ByteArray,w:Int,h:Int,state:FloatArray):FloatArray?
}

// The camera may use an arbitrary signed epoch. Only relative order is portable.
// Dwell, freshness, deadlines and throttling use elapsedRealtime independently.
internal class CameraOrder {
 private var previous:Long?=null
 fun accept(value:Long):Boolean {
  val last=previous
  if(last!=null && value<=last)return false
  previous=value
  return true
 }
}

internal class Stability {
 private var start=-1L
 private var last=-1L
 fun update(t:Long,good:Boolean):Boolean {
  if(!good || t<=last || t-last>200) start=-1
  last=t
  if(!good) return false
  if(start<0) start=t
  return t-start>=400
 }
}

internal data class Result(val id:Long,val at:Long,val message:Int,val quad:FloatArray?=null,val goal:Float=0f,val initial:Boolean=false,val engine:Int=0,val recovering:Boolean=false)
internal class Pipeline(private val w:Int,private val h:Int,private val diagnostics:Boolean=false,private val encoder:()->SceneEncoder?={null}) {
 private var previousZoom=1f
 private var id=-1L
 private var ref:ByteArray?=null
 private var prev:ByteArray?=null
 private var transform=floatArrayOf(1f,0f,0f,0f)
 private var boxes=listOf<FloatArray>()
 private var ended=false
 private var dwell=Stability()
 private var guidance=Guidance()
 private var last=0L
 private var lastGood=0L
 private var cost=0L
 private var tracked=0
 private var recovery=TrackingRecovery()
 private var cameraTime=CameraOrder()
 private val hints=intArrayOf(R.string.hold,R.string.left,R.string.right,R.string.up,R.string.down,R.string.level,R.string.zin,R.string.zout)
 fun process(proxy:ImageProxy,request:ShotPlan,zoom:Float,pending:Boolean,slow:Boolean,rotating:Boolean=false):Result? {
  val now=SystemClock.elapsedRealtime()
  if(id!=request.id) {
   id=request.id;previousZoom=zoom
   cameraTime=CameraOrder()
   prev=null;ref=null;boxes=emptyList();ended=false;last=0;recovery=TrackingRecovery();tracked=0
   transform=floatArrayOf(1f,0f,0f,0f)
   dwell=Stability();guidance=Guidance()
  }
  if(ended || now-last < if(slow) 100 else if(cost>12) 60 else 30) return null
  val stamp=proxy.imageInfo.timestamp
  if(!cameraTime.accept(stamp)){dwell.update(now,false);return null}
  val stale=last>0 && now-last>350
  last=now
  fun stop(text:Int):Result { ended=true;return Result(id,now,text) }
  if(stale) dwell.update(now,false)
  if(stale && ref!=null && now-lastGood>2500)return stop(R.string.lost)
  val p=proxy.planes[0]
  val b=p.buffer.slice()
  val buf=if(b.isDirect)b else ByteBuffer.allocateDirect(b.remaining()).apply{put(b);flip()}
  val c=proxy.cropRect
  val current=Native.luma(buf,intArrayOf(proxy.width,proxy.height,p.rowStride,p.pixelStride,c.left,c.top,c.right,c.bottom,proxy.imageInfo.rotationDegrees,w,h))?:return stop(R.string.poor)
  if(ref==null){
   if(pending)return null
   val begin=System.nanoTime()
   val manual=ShotBox.from(request.manual)
   val fixedZoom=request.maxZoom<=request.zoomRef+.001f
   val cap=if(fixedZoom)2.5f else (request.maxZoom/request.zoomRef).coerceIn(1f,2.5f)
   val minimum=(1f/cap).coerceIn(.4f,1f)
   var engine=0
   val chosen=if(manual!=null)manual else {
    // Snapshot once; RGB conversion and semantic discovery are not repeated during tracking.
    val raw=RgbSampler.convert(proxy.width,proxy.height,c.left,c.top,c.right,c.bottom,
     proxy.imageInfo.rotationDegrees,w,h,proxy.planes.map{YuvPlane(it.buffer.slice(),it.rowStride,it.pixelStride)})
    val faceBoxes=Native.detectSubjects(current,w,h)?.asList()?.chunked(4)?.mapNotNull{ShotBox.from(it.toFloatArray())}.orEmpty()
    val subject=if(faceBoxes.isEmpty())null else ShotBox(
     (faceBoxes.minOf{it.left}-.035f).coerceAtLeast(0f),
     (faceBoxes.minOf{it.top}-.045f).coerceAtLeast(0f),
     (faceBoxes.maxOf{it.right}+.035f).coerceAtMost(1f),
     (faceBoxes.maxOf{it.bottom}+.045f).coerceAtMost(1f))
    if(raw==null){
     engine=R.string.local_luma
     Native.candidates(current,w,h,subject?.array()?:floatArrayOf(),cap)?.take(4)?.toFloatArray()?.let{ShotBox.from(it)}
    }else{
     val model=if(slow)null else encoder()
     val prediction=if(model?.available==true)runCatching{model.recommend(raw,subject,minimum)}.getOrNull()else null
     val usable=prediction.orEmpty().firstOrNull{it.valid()&&it.width>=minimum-.0001f&&(subject==null||it.contains(subject))}
     if(usable!=null){
      engine=R.string.local_ai;usable
     }else{
      engine=R.string.local_rgb;ColorCoach.recommend(raw,subject,minScale=minimum).firstOrNull()
     }
    }
   }?:return stop(R.string.poor)
   val elapsed=(System.nanoTime()-begin)/1000
   if(diagnostics)android.util.Log.i("BidikPerf","scan_us=$elapsed engine=$engine")
   if(SystemClock.elapsedRealtime()-now>300)return stop(R.string.lost)
   if(manual==null&&chosen.width>.997f)return Result(id,now,R.string.keep,initial=true,engine=engine).also{ended=true}
   ref=current;prev=current;lastGood=now;boxes=listOf(chosen.array())
   val d=direction(chosen.cx-.5f,chosen.cy-.5f,chosen.width)
   return Result(id,now,hints[d],chosen.quad(),zoomGoal(request.zoomRef,chosen.width),initial=true,engine=engine)
  }
  val old=prev?:return stop(R.string.lost)
  val box=boxes.first()
  val anchor=ref?:return stop(R.string.lost)
  val begin=System.nanoTime()
  val step=Native.track(anchor,old,current,w,h,transform+box+(zoom/previousZoom))
  // Correct cumulative drift using a direct observation. Never replace the immutable anchor.
  val direct=if(step==null||stale||(++tracked%20==0 && step[5]>0))
    Native.track(anchor,anchor,current,w,h,floatArrayOf(1f,0f,0f,0f)+box+(zoom/request.zoomRef)) else null
  val track=if(direct!=null && direct[6]>=20 && direct[7]<1f)direct else step
  val us=(System.nanoTime()-begin)/1000
  cost=(cost*3+us/1000)/4
  if(diagnostics)android.util.Log.i("BidikPerf","track_us=$us time=$now valid=${track!=null} recovering=${recovery.active||stale} inliers=${track?.get(6)} rms=${track?.get(7)}")

  if(track==null) {
   guidance.update(0)
   dwell.update(now,false)
   return if(recovery.miss(now))stop(R.string.lost) else Result(id,now,R.string.recovering,recovering=true)
  }
  val recovering=recovery.active||stale||step==null
  recovery.reset();lastGood=now
  previousZoom=zoom
  prev=current
  transform=track.copyOfRange(0,4)
  val quad=track.copyOfRange(8,16)
  val width=kotlin.math.hypot(track[0],track[1])*(box[2]-box[0])
  val roll=Math.toDegrees(kotlin.math.atan2(track[1],track[0]).toDouble()).toFloat()
  val direction=direction((quad[0]+quad[4]-1)/2,(quad[1]+quad[5]-1)/2,width,roll)
  val steady=!rotating&&!recovering&&!pending&&direction==0&&step[5]>0&&track[7]<1f
  val settled=dwell.update(now,steady)
  val goal=zoomGoal(request.zoomRef,box[2]-box[0])
  val filled=abs(width-1f)<.05f && abs(zoom/goal-1f)<.025f
  val message=when {
   settled&&goal>request.maxZoom+.001f -> R.string.closer
   settled&&filled -> R.string.ready
   settled&&abs(zoom/goal-1f)>.025f -> R.string.zooming
   settled&&width<.95f -> R.string.zin
   settled&&width>1.05f -> R.string.zout
   else -> hints[guidance.update(direction)]
  }
  return Result(id,now,message,quad,goal)

 }
}

// Debounce only direction changes. Readiness and loss always use raw evidence.
internal class Guidance {
 private var shown=0
 private var candidate=0
 fun update(value:Int):Int{
  if(value==0||shown==0||value==candidate)shown=value
  candidate=value
  return shown
 }
}
