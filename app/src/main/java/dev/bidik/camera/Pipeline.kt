package dev.bidik.camera

import android.graphics.*
import android.os.SystemClock
import androidx.camera.core.ImageProxy
import java.nio.ByteBuffer
import kotlin.math.abs

internal object Native {
 init { System.loadLibrary("frame_jni") }
 external fun luma(buffer:ByteBuffer,meta:IntArray):ByteArray?
 external fun scan(image:ByteArray,w:Int,h:Int,subject:FloatArray,weights:FloatArray):FloatArray?
 external fun track(reference:ByteArray,previous:ByteArray,current:ByteArray,w:Int,h:Int,state:FloatArray):FloatArray?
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

internal data class Request(val id:Long,val subject:FloatArray?,val manual:FloatArray?,val selected:Int=-1)
internal data class Result(val id:Long,val at:Long,val message:Int,val quad:FloatArray?=null,val choices:List<Pair<Bitmap,Int>>?=null)
internal class Pipeline(private val w:Int,private val h:Int,private val weights:FloatArray) {
 private var id=-1L
 private var ref:ByteArray?=null
 private var prev:ByteArray?=null
 private var transform=floatArrayOf(1f,0f,0f,0f)
 private var boxes=listOf<FloatArray>()
 private var ended=false
 private var dwell=Stability()
 private var last=0L
 private var failures=0
 private var attempts=0
 private var cameraTime=Long.MIN_VALUE
 private val hints=intArrayOf(R.string.hold,R.string.left,R.string.right,R.string.up,R.string.down,R.string.level,R.string.zin,R.string.zout)
 fun process(proxy:ImageProxy,request:Request,pending:Boolean,slow:Boolean):Result? {
  val now=SystemClock.elapsedRealtime()
  if(id!=request.id) {
   id=request.id
   cameraTime=Long.MIN_VALUE
   prev=null;ref=null;boxes=emptyList();ended=false;last=0;failures=0;attempts=0
   transform=floatArrayOf(1f,0f,0f,0f)
   dwell=Stability()
  }
  if(ended || now-last < if(slow) 110 else 42) return null
  val stamp=proxy.imageInfo.timestamp
  if(stamp<=cameraTime){dwell.update(now,false);return null}
  cameraTime=stamp
  val stale=last>0 && now-last>350
  last=now
  fun stop(text:Int):Result { ended=true;return Result(id,now,text) }
  if(stale && ref!=null) return stop(R.string.lost)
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
   if(pending||stable==null||stable[5]==0f) return if(++attempts>24)stop(R.string.poor) else null
   ref=current
   if(manual!=null){boxes=listOf(manual);return null}
   val list=Native.scan(current,w,h,request.subject?:floatArrayOf(),weights)?:return stop(R.string.poor)
   if(list.isEmpty())return stop(R.string.poor)
   boxes=list.asList().chunked(4).map{it.toFloatArray()}
   val image=Bitmap.createBitmap(IntArray(w*h){val y=current[it].toInt() and 255;Color.rgb(y,y,y)},w,h,Bitmap.Config.ARGB_8888)
   val choices=boxes.map {
    val x=(it[0]*w).toInt();val y=(it[1]*h).toInt()
    val width=(it[2]*w).toInt()-x
    Bitmap.createBitmap(image,x,y,width,(it[3]*h).toInt()-y) to when {
     width==w->R.string.keep
     width>w*0.78->R.string.wider
     else->R.string.closer
    }
   }
   return Result(id,now,R.string.choose,choices=choices)
  }
  val selected=if(manual!=null)0 else request.selected
  val box=boxes.getOrNull(selected)?:boxes.first()
  val track=Native.track(ref?:old,old,current,w,h,transform+box)
  if(track==null) {
   dwell.update(now,false)
   return if(++failures>=3)stop(R.string.lost) else Result(id,now,R.string.hold)
  }
  failures=0
  prev=current
  transform=track.copyOfRange(0,4)
  if(selected<0)return null
  val direction=track[4].toInt()
  val ready=dwell.update(now,!pending&&direction==0&&track[5]>0&&track[7]<1f)
  return Result(id,now,if(ready)R.string.ready else hints[direction],track.copyOfRange(8,16))
 }
}
