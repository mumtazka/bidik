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

internal data class Result(val id:Long,val at:Long,val message:Int,val quad:FloatArray?=null,val goal:Float=0f)
internal class Pipeline(private val w:Int,private val h:Int,private val diagnostics:Boolean=false,private val weights:()->FloatArray?={null}) {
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
 private var failedAt=-1L
 private var failures=0
 private var attempts=0
 private var cameraTime=CameraOrder()
 private val hints=intArrayOf(R.string.hold,R.string.left,R.string.right,R.string.up,R.string.down,R.string.level,R.string.zin,R.string.zout)
 fun process(proxy:ImageProxy,request:ShotPlan,zoom:Float,pending:Boolean,slow:Boolean,rotating:Boolean=false):Result? {
  val now=SystemClock.elapsedRealtime()
  if(id!=request.id) {
   id=request.id;previousZoom=zoom
   cameraTime=CameraOrder()
   prev=null;ref=null;boxes=emptyList();ended=false;last=0;failures=0;attempts=0;failedAt=-1;tracked=0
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
  val old=prev
  if(old==null){
   prev=current
   // Bind a drawn or cloud-selected crop immediately, before the user starts panning.
   request.manual?.let{ref=current;lastGood=now;boxes=listOf(it)}
   return null
  }
  if(ref==null){
   val stable=Native.track(ref?:old,old,current,w,h,transform+floatArrayOf(0f,0f,1f,1f))
   prev=current
   if(pending||rotating||stable==null||stable[5]==0f) return if(++attempts>24)stop(R.string.poor) else null
   ref=current;lastGood=now
   val start=System.nanoTime()
   val cap=request.maxZoom/request.zoomRef
   val learned=weights()?.let{model->
    runCatching{Native.scan(current,w,h,floatArrayOf(),model)}.getOrNull()
   }
   val feasible=learned?.asList()?.chunked(4)?.firstOrNull{r->
    r.size==4 && r.all{it in 0f..1f} && r[2]>r[0] && r[3]>r[1] &&
     abs((r[2]-r[0])-(r[3]-r[1]))<.003f && (r[2]-r[0])*cap>=.9999f
   }?.toFloatArray()
   val choices=feasible?:Native.candidates(current,w,h,floatArrayOf(),cap)
   if(diagnostics)android.util.Log.i("BidikPerf","rank_ms=${(System.nanoTime()-start)/1000000.0} learned=${feasible!=null}")
   if(choices==null||choices.size<4)return stop(R.string.poor)
   boxes=listOf(choices.copyOf(4))
   if(boxes.first()[2]-boxes.first()[0]>.997f)return stop(R.string.keep)
   return null
  }
  val box=boxes.first()
  val anchor=ref?:return stop(R.string.lost)
  val begin=System.nanoTime()
  val step=Native.track(anchor,old,current,w,h,transform+box+(zoom/previousZoom))
  // Correct cumulative drift using a direct observation. Never replace the immutable anchor.
  val direct=if(step==null||stale||(++tracked%20==0 && step[5]>0))
    Native.track(anchor,anchor,current,w,h,floatArrayOf(1f,0f,0f,0f)+box) else null
  val track=if(direct!=null && direct[6]>=20 && direct[7]<1f)direct else step
  val us=(System.nanoTime()-begin)/1000
  cost=(cost*3+us/1000)/4
  if(diagnostics)android.util.Log.i("BidikPerf","track_us=$us time=$now valid=${track!=null} recovering=${failures>0||stale} inliers=${track?.get(6)} rms=${track?.get(7)}")

  if(track==null) {
   guidance.update(0)
   dwell.update(now,false)
   if(failedAt<0)failedAt=now
   failures++
   return if(now-failedAt>=850||failures>=18)stop(R.string.lost) else Result(id,now,R.string.hold)
  }
  val recovering=failures>0||stale||step==null
  failures=0;failedAt=-1;lastGood=now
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
