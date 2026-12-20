package dev.bidik.camera

import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import org.junit.Assert.*
import org.junit.Test

class VisionTest {
 private val proposal=floatArrayOf(.1f,.1f,.9f,.9f)
 private fun load(engine:Engine)=FloatArray(engine.count){1f}

 @Test fun fallbackAfterMalformedOrMissingModel(){
  for(data in listOf(FloatArray(511),FloatArray(512),FloatArray(512){Float.NaN},FloatArray(512){Float.POSITIVE_INFINITY})){
   val engines=Engines({if(it==Engine.VISION)data else load(it)})
   assertEquals(Engine.RANK8,engines.scan(Engine.VISION,false){proposal}?.engine)
  }
  val engines=Engines({if(it!=Engine.LITE)error("missing") else load(it)})
  assertEquals(Engine.LITE,engines.scan(Engine.VISION,false){proposal}?.engine)
 }
 @Test fun throttlingDoesNotLoadModelsOrPermanentlyDisableThem(){
  val loaded=mutableListOf<Engine>()
  val engines=Engines({loaded+=it;load(it)})
  assertEquals(Engine.LITE,engines.scan(Engine.VISION,true){proposal}?.engine)
  assertEquals(listOf(Engine.LITE),loaded)
  repeat(3){assertEquals(Engine.VISION,engines.scan(Engine.VISION,false){proposal}?.engine)}
  assertEquals(listOf(Engine.LITE,Engine.VISION),loaded)
 }
 @Test fun lateResultIgnoredAndBlocked(){
  var time=0L
  val engines=Engines(::load){time}
  var calls=0
  repeat(2){
   val scan=engines.scan(Engine.VISION,false){
    if(it.size==512){time+=301_000_000;calls++}
    proposal
   }
   assertEquals(Engine.RANK8,scan?.engine)
  }
  assertEquals(1,calls)
 }
 @Test fun badNativeBoxesAndOom(){
  assertEquals(Engine.LITE,Engines(::load).scan(Engine.VISION,false){
   if(it.isNotEmpty())throw OutOfMemoryError("test")
   proposal
  }?.engine)
  assertEquals(Engine.RANK8,Engines(::load).scan(Engine.VISION,false){
   if(it.size==512)floatArrayOf(-1f,0f,1f,1f) else proposal
  }?.engine)
 }
 @Test fun exactlyOneCompletionAcrossTimeoutAndCallbacks(){
  val gate=CaptureGate()
  val start=CountDownLatch(1)
  val results=BooleanArray(3)
  val racers=results.indices.map{i->Thread{start.await();results[i]=gate.claim()}.apply{start()}}
  start.countDown()
  racers.forEach{it.join()}
  assertEquals(1,results.count{it})
  assertFalse(gate.claim())
 }
 @Test fun chromaMatchesStridedCroppedRotatedLuma(){
  val bytes=ByteBuffer.allocate(24)
  for(i in 0 until 4)bytes.put(8+(i/2)*8+2+(i%2)*2,(128+i*20).toByte())
  val v=Chroma(bytes,8,2)
  val out=IntArray(4)
  for((angle,order) in mapOf(0 to listOf(0,1,2,3),90 to listOf(2,0,3,1),180 to listOf(3,2,1,0),270 to listOf(1,3,0,2))){
   previewPixels(out,ByteArray(4){81},2,2,2,2,4,4,angle,null,v)
   assertEquals(order,out.map{((it shr 16 and 255)-76+1)/32})
  }
  assertEquals(0,v.sample(0,100))
 }
 @Test fun saturatedRed(){
  val out=IntArray(1)
  previewPixels(out,byteArrayOf(81),1,1,0,0,1,1,0,Chroma(ByteBuffer.wrap(byteArrayOf(90)),1,1),Chroma(ByteBuffer.wrap(byteArrayOf(240.toByte())),1,1))
  assertEquals(0xffff0000.toInt(),out[0])
 }
}
