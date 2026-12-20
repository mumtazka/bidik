package dev.bidik.camera

import java.nio.ByteBuffer

internal class Chroma(private val bytes:ByteBuffer,private val row:Int,private val pixel:Int){
 fun sample(x:Int,y:Int):Int {
  val index=(y shr 1)*row+(x shr 1)*pixel
  return if(index in 0 until bytes.limit())(bytes.get(index).toInt() and 255)-128 else 0
 }
}

// Match frame-jni's crop and clockwise rotation exactly. Chroma is sampled
// only for the single source image that supplied the ranked proposals.
internal fun previewPixels(out:IntArray,luma:ByteArray,w:Int,h:Int,left:Int,top:Int,
 width:Int,height:Int,angle:Int,u:Chroma?,v:Chroma?){
 for(j in 0 until h)for(i in 0 until w){
  val x=left+when(angle){
   90->j*width/h
   180->width-1-i*width/w
   270->width-1-j*width/h
   else->i*width/w
  }
  val y=top+when(angle){
   90->height-1-i*height/w
   180->height-1-j*height/h
   270->i*height/w
   else->j*height/h
  }
  val index=j*w+i
  val c=298*((luma[index].toInt() and 255)-16)+128
  val d=u?.sample(x,y)?:0
  val e=v?.sample(x,y)?:0
  val r=((c+409*e) shr 8).coerceIn(0,255)
  val g=((c-100*d-208*e) shr 8).coerceIn(0,255)
  val b=((c+516*d) shr 8).coerceIn(0,255)
  out[index]=0xff000000.toInt() or (r shl 16) or (g shl 8) or b
 }
}
