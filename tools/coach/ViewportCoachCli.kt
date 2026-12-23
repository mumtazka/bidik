package dev.bidik.camera
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Host runner for the phone's actual stride-aware sampler and crop head.
 * The ONNX feature tensor is produced by the independent Python ORT runner. */
private fun buffer(f:File)=ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
fun main(args:Array<String>){
 require(args.size>=2)
 when(args[0]){
  "sample"->for(line in File(args[1]).readLines()){
   val v=line.split('\t');val id=v[0];val w=v[1].toInt();val h=v[2].toInt()
   val yRow=v[3].toInt();val uvRow=v[4].toInt()
   val y=YuvPlane(buffer(File(v[5])),yRow,1)
   val u=YuvPlane(buffer(File(v[6])),uvRow,1)
   val chroma=YuvPlane(buffer(File(v[7])),uvRow,1)
   val start=System.nanoTime()
   val frame=RgbSampler.convert(w,h,0,0,w,h,0,w,h,listOf(y,u,chroma))!!
   val ms=(System.nanoTime()-start)/1e6
   val rgb=ByteArray(w*h*3)
   for(i in frame.pixels.indices){val p=frame.pixels[i];rgb[i*3]=(p shr 16).toByte();rgb[i*3+1]=(p shr 8).toByte();rgb[i*3+2]=p.toByte()}
   File(v[8]).writeBytes(rgb)
   val subject=if(v.size>9&&v[9].isNotBlank())ShotBox.from(v[9].split(',').map{it.toFloat()}.toFloatArray())else null
   val ts=System.nanoTime()
   val color=ColorCoach.recommend(frame,subject,minScale=.4f).firstOrNull()?:ShotBox.FULL
   println(listOf(id,ms,(System.nanoTime()-ts)/1e6,*color.array().toTypedArray()).joinToString("\t"))
  }
  "rank"->{
   val head=buffer(File(args[2]))
   val hidden=head.int;val bias=head.double;val gain=head.double
   val weights=DoubleArray(if(hidden==0)641 else 641*hidden){head.double}
   val h=if(hidden==0)null else DoubleArray(hidden){head.double}
   val o=if(hidden==0)null else DoubleArray(hidden){head.double}
   val rank=RgbRankHead(weights,bias,gain,h,o)
   for(line in File(args[1]).readLines()){
    val v=line.split('\t');val id=v[0]
    val data=buffer(File(v[1]))
    val vals=DoubleArray(28*28*104){data.float.toDouble()}
    val subject=if(v.size>2&&v[2].isNotBlank())ShotBox.from(v[2].split(',').map{it.toFloat()}.toFloatArray())else null
    val start=System.nanoTime()
    val shot=rank.recommend(SpatialPool(104,28,vals),subject,minScale=.4f).firstOrNull()?:ShotBox.FULL
    val ms=(System.nanoTime()-start)/1e6
    println(listOf(id,ms,*shot.array().toTypedArray()).joinToString("\t"))
   }
  }
  else->error("unknown mode")
 }
}
