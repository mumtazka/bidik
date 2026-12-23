package dev.bidik.camera

import java.nio.ByteBuffer

/** No access to ImageProxy outside the analyzer callback; handles planar/interleaved chroma. */
internal data class YuvPlane(val buffer:ByteBuffer,val rowStride:Int,val pixelStride:Int){
 fun at(x:Int,y:Int):Int? {
  if(x<0 || y<0 || rowStride<=0 || pixelStride<=0)return null
  val i=y.toLong()*rowStride+x.toLong()*pixelStride
  if(i<0||i>=buffer.limit())return null
  return buffer.get(i.toInt()).toInt() and 255
 }
}
internal data class RgbFrame(val width:Int,val height:Int,val pixels:IntArray)
internal object RgbSampler {
 fun convert(width:Int,height:Int,left:Int,top:Int,right:Int,bottom:Int,rotation:Int,outW:Int,outH:Int,planes:List<YuvPlane>):RgbFrame?{
  if(width !in 1..16384||height !in 1..16384||left<0||top<0||right>width||bottom>height||right<=left||bottom<=top||
    outW !in 1..640||outH !in 1..640||planes.size!=3||rotation !in setOf(0,90,180,270))return null
  val w=right-left;val h=bottom-top
  val out=IntArray(outW*outH)
  for(y in 0 until outH)for(x in 0 until outW){
   // Map exactly like the native upright luma sampler, without per-pixel Pair allocation.
   val sx=left+when(rotation){0->x*w/outW;90->y*w/outH;180->w-1-x*w/outW;else->w-1-y*w/outH}
   val sy=top+when(rotation){0->y*h/outH;90->h-1-x*h/outW;180->h-1-y*h/outH;else->x*h/outW}
   val yy=planes[0].at(sx,sy)?:return null
   val u=(planes[1].at(sx/2,sy/2)?:return null)-128
   val v=(planes[2].at(sx/2,sy/2)?:return null)-128
   // BT.601 limited range; bounded integer conversion, no intermediate bitmap.
   val c=(yy-16).coerceAtLeast(0)
   val r=((298*c+409*v+128) shr 8).coerceIn(0,255)
   val g=((298*c-100*u-208*v+128) shr 8).coerceIn(0,255)
   val b=((298*c+516*u+128) shr 8).coerceIn(0,255)
   out[y*outW+x]=0xff000000.toInt() or (r shl 16) or (g shl 8) or b
  }
  return RgbFrame(outW,outH,out)
 }
}
