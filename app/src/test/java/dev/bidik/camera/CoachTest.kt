package dev.bidik.camera

import java.nio.ByteBuffer
import org.junit.Test
import org.junit.Assert.*
import kotlin.math.abs

class CoachTest{
 private fun plane(data:ByteArray,row:Int,pixel:Int=1)=YuvPlane(ByteBuffer.wrap(data),row,pixel)
 @Test fun rgbRotationAndPaddedPlanes(){
  // Non-square Y plane, padded rows, UV interleaved with separate slices.
  val y=byteArrayOf(16,80,120,0,40,100,(-20).toByte(),0)
  val u=plane(byteArrayOf(-128,44,-128,55),4,2)
  val v=plane(byteArrayOf(-128,66,-128,77),4,2)
  val planes=listOf(plane(y,4),u,v)
  val normal=RgbSampler.convert(3,2,0,0,3,2,0,3,2,planes)!!
  val rotated=RgbSampler.convert(3,2,0,0,3,2,90,2,3,planes)!!
  assertArrayEquals(intArrayOf(normal.pixels[3],normal.pixels[0],normal.pixels[4],normal.pixels[1],normal.pixels[5],normal.pixels[2]),rotated.pixels)
  val reverse=RgbSampler.convert(3,2,0,0,3,2,180,3,2,planes)!!
  assertArrayEquals(normal.pixels.reversedArray(),reverse.pixels)
  val ccw=RgbSampler.convert(3,2,0,0,3,2,270,2,3,planes)!!
  assertArrayEquals(intArrayOf(normal.pixels[2],normal.pixels[5],normal.pixels[1],normal.pixels[4],normal.pixels[0],normal.pixels[3]),ccw.pixels)
 }
 @Test fun rejectsBadChromaWithoutCrashing(){
  assertNull(RgbSampler.convert(4,4,0,0,4,4,0,4,4,listOf(plane(ByteArray(16),4),plane(ByteArray(1),2),plane(ByteArray(4),2))))
  assertNull(RgbSampler.convert(4,4,-1,0,4,4,0,4,4,emptyList()))
 }
 @Test fun rgbIsColorNotLuma(){
  val planes=listOf(plane(ByteArray(4){82},2),plane(byteArrayOf(90),1),plane(byteArrayOf((-16).toByte()),1))
  val frame=RgbSampler.convert(2,2,0,0,2,2,0,2,2,planes)!!
  val pixel=frame.pixels[0]
  assertTrue(((pixel shr 16) and 255)>220 && (pixel and 255)<25)
 }
 @Test fun geometryPreservesSubjectAndAspect(){
  val subject=ShotBox(.1f,.16f,.45f,.80f)
  val boxes=ShotGeometry.candidates(subject)
  assertTrue(boxes.size>4)
  for(b in boxes){assertTrue(b.valid()&&b.contains(subject));assertEquals(b.width,b.height,1e-5f)}
  val sorted=ShotGeometry.distinct(boxes.map{it to it.area.toDouble()})
  assertTrue(sorted.size<=3)
  for(i in sorted.indices)for(j in 0 until i)assertTrue(sorted[i].iou(sorted[j])<=.781f)
 }
 @Test fun initialGuidance(){
  assertEquals(1,ShotGeometry.hint(ShotBox(.0f,.25f,.5f,.75f)))
  assertEquals(2,ShotGeometry.hint(ShotBox(.5f,.25f,1f,.75f)))
  assertEquals(3,ShotGeometry.hint(ShotBox(.25f,0f,.75f,.5f)))
  assertEquals(4,ShotGeometry.hint(ShotBox(.25f,.5f,.75f,1f)))
  assertEquals(6,ShotGeometry.hint(ShotBox(.25f,.25f,.75f,.75f)))
  assertEquals(0,ShotGeometry.hint(ShotBox.FULL))
 }
 @Test fun colorCoachNoFakeShotInFlatScene(){
  val a=ColorCoach.recommend(RgbFrame(32,32,IntArray(1024){0xff777777.toInt()}),null)
  assertEquals(listOf(ShotBox.FULL),a)
  val subject=ShotBox(.05f,.2f,.35f,.7f)
  val p=IntArray(64*64){i->if(i%64<24&&i/64 in 13..44)0xffffbb22.toInt()else 0xff777777.toInt()}
  val shots=ColorCoach.recommend(RgbFrame(64,64,p),subject)
  assertTrue(shots.isNotEmpty());assertTrue(shots.all{it.contains(subject)&&it.valid()})
 }
 @Test fun adaptiveCropVariesBySubjectSizeAndZoomLimit(){
  fun image(side:Int):RgbFrame {
   val n=112
   return RgbFrame(n,n,IntArray(n*n){i->
    val x=i%n;val y=i/n
    if(abs(x-56)<side/2&&abs(y-56)<side/2)0xffffbb22.toInt() else 0xff555555.toInt()
   })
  }
  val widths=listOf(16,42,85).map{ColorCoach.recommend(image(it),null).first().width}
  assertTrue("expected distinct scale: $widths",widths[0]<widths[1]&&widths[1]<widths[2])
  assertTrue("crop widths: $widths",widths[0]<=.65001f&&widths[2]>=.79999f)
  val limit=ColorCoach.recommend(image(16),null,minScale=.77f).first()
  assertTrue(limit.width>=.77f-1e-5f)
  for(s in listOf(.4f,.59f,.77f,1f)){
   val candidates=ShotGeometry.candidates(null,minScale=s)
   assertTrue(candidates.all{it.valid()&&it.width>=s-1e-6f})
   assertTrue(candidates.any{abs(it.width-s)<1e-5f})
  }
 }
 @Test fun recoverOnlyForBoundedGap(){
  val r=TrackingRecovery()
  assertFalse(r.active)
  assertFalse(r.miss(100))
  assertTrue(r.active)
  assertFalse(r.miss(500))
  assertFalse(r.miss(949))
  assertTrue(r.miss(950))
  r.reset()
  assertFalse(r.active)
  repeat(17){assertFalse(r.miss(1000+it.toLong()))}
  assertTrue(r.miss(1018))
 }
 @Test fun pooledFeaturesMatchAnalyticIntegral(){
  val map=SpatialPool(1,4,DoubleArray(16){it.toDouble()})
  assertEquals(120.0,map.sum(ShotBox.FULL)[0],1e-8)
  assertEquals(10.0,map.sum(ShotBox(0f,0f,.5f,.5f))[0],1e-8)
  val f=map.feature(ShotBox(0f,0f,.5f,.5f))
  assertEquals(23,f.size)
  assertEquals(-5.0,f[17],1e-8)
  assertEquals(10.0/6.0,f[18],1e-8)
 }
 @Test fun modelRejectsInvalidHeadAndRespectsSubject(){
  assertThrows(IllegalArgumentException::class.java){RgbRankHead(DoubleArray(2),0.0)}
  assertThrows(IllegalArgumentException::class.java){RgbRankHead(DoubleArray(641){Double.NaN},0.0)}
  val map=SpatialPool(104,28,DoubleArray(104*28*28))
  val weights=DoubleArray(641);weights[8]=1.0
  val h=RgbRankHead(weights,0.0)
  assertEquals(1.0,h.score(map,ShotBox.FULL),1e-8)
  val s=ShotBox(.2f,.2f,.7f,.7f)
  assertTrue(h.recommend(map,s).all{it.contains(s)})
 }
 @Test fun mobileRankScoreMatchesPythonReference(){
  val values=DoubleArray(28*28*104){((it*37+13)%251)/251.0}
  val weights=DoubleArray(641){((it*31+7)%113-56)/500.0}
  val head=RgbRankHead(weights,.123)
  val score=head.score(SpatialPool(104,28,values),ShotBox(.125f,.125f,.875f,.875f))
  // Independent NumPy integral + feature layout reference.
  assertEquals(.2533049912255732,score,1e-8)
 }
 @Test fun hiddenHeadAndZoomCap(){
  val weights=DoubleArray(641*24);weights[8]=2.0;weights[641+8]=-1.0
  val hidden=DoubleArray(24){0.0};hidden[1]=.5
  val out=DoubleArray(24);out[0]=.3;out[1]=.8
  val head=RgbRankHead(weights,.1,0.0,hidden,out)
  val map=SpatialPool(104,28,DoubleArray(104*28*28))
  assertEquals(.7,head.score(map,ShotBox.FULL),1e-8)
  assertTrue(head.recommend(map,null,minScale=.72f).all{it.width>=.71999f})
  assertThrows(IllegalArgumentException::class.java){RgbRankHead(DoubleArray(10),0.0,0.0,DoubleArray(24),DoubleArray(24))}
 }
}
