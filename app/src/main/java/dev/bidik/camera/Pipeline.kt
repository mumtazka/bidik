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

internal data class Request(val id:Long,val subject:FloatArray?,val manual:FloatArray?,val selected:Int=-1,val engine:Engine=Engine.LITE)
internal data class Result(val id:Long,val at:Long,val message:Int,val quad:FloatArray?=null,val choices:List<Pair<Bitmap,Int>>?=null,val engine:Engine=Engine.LITE)
internal class Pipeline(private val w:Int,private val h:Int,private val engines:Engines,private val diagnostics:Boolean=false) {
 private val pixels by lazy{IntArray(w*h)}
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
 fun process(proxy:ImageProxy,request:Request,pending:Boolean,slow:Boolean,rotating:Boolean=false):Result? {
  val now=SystemClock.elapsedRealtime()
  if(id!=request.id) {
   id=request.id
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
  if(old==null){prev=current;return null}
  val manual=request.manual
  if(ref==null){
   val stable=Native.track(ref?:old,old,current,w,h,transform+floatArrayOf(0f,0f,1f,1f))
   prev=current
   if(pending||rotating||stable==null||stable[5]==0f) return if(++attempts>24)stop(R.string.poor) else null
   ref=current;lastGood=now
   if(manual!=null){boxes=listOf(manual);return null}
   val begin=System.nanoTime()
   val ranked=engines.scan(request.engine,slow){weights->
    Native.scan(current,w,h,request.subject?:floatArrayOf(),weights)
   }?:return stop(R.string.poor)
   if(diagnostics)android.util.Log.i("BidikPerf","scan_us=${(System.nanoTime()-begin)/1000} weights=${ranked.engine.count} requested=${request.engine} actual=${ranked.engine}")
   if(ranked.boxes.isEmpty())return stop(R.string.poor)
   boxes=ranked.boxes.asList().chunked(4).map{it.toFloatArray()}
   fun chroma(index:Int)=proxy.planes.getOrNull(index)?.let{Chroma(it.buffer.slice(),it.rowStride,it.pixelStride)}
   previewPixels(pixels,current,w,h,c.left,c.top,c.width(),c.height(),proxy.imageInfo.rotationDegrees,chroma(1),chroma(2))
   val image=Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
   val choices=boxes.map {
    val x=(it[0]*w).toInt();val y=(it[1]*h).toInt()
    val width=(it[2]*w).toInt()-x
    Bitmap.createBitmap(image,x,y,width,(it[3]*h).toInt()-y) to when {
     width==w->R.string.keep
     width>w*0.78->R.string.wider
     else->R.string.closer
    }
   }
   return Result(id,now,R.string.choose,choices=choices,engine=ranked.engine)
  }
  val selected=if(manual!=null)0 else request.selected
  val box=boxes.getOrNull(selected)?:boxes.first()
  val anchor=ref?:return stop(R.string.lost)
  val begin=System.nanoTime()
  val step=Native.track(anchor,old,current,w,h,transform+box)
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
   return if(now-failedAt>=850||failures>=18)stop(R.string.lost) else if(selected>=0)Result(id,now,R.string.hold) else null
  }
  val recovering=failures>0||stale||step==null
  failures=0;failedAt=-1;lastGood=now
  prev=current
  transform=track.copyOfRange(0,4)
  if(selected<0)return null
  val direction=track[4].toInt()
  val ready=dwell.update(now,!rotating&&!recovering&&!pending&&direction==0&&step[5]>0&&track[7]<1f)
  return Result(id,now,if(ready)R.string.ready else hints[guidance.update(direction)],track.copyOfRange(8,16))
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
