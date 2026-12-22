package dev.bidik.camera

import org.junit.Test
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class CloudTest {
 @Test fun cancellationAndLateCallback(){
  val epoch=ScanEpoch()
  val start=epoch.current
  assertTrue(epoch.fresh(start,1000))
  assertFalse(epoch.fresh(start,7000))
  epoch.invalidate()
  assertFalse(epoch.fresh(start,100))
  assertTrue(epoch.fresh(epoch.current,100))
 }
 @Test fun cropBoundsAndZoom(){
  assertTrue(PlanGuard.valid(floatArrayOf(.1f,.2f,.6f,.7f),2f))
  assertFalse(PlanGuard.valid(floatArrayOf(.1f,.2f,.6f,.7f),1.8f))
  assertFalse(PlanGuard.valid(floatArrayOf(Float.NaN,0f,1f,1f),2f))
  assertFalse(PlanGuard.valid(floatArrayOf(.1f,.2f,.6f,.9f),2f))
 }
 @Test fun invalidSelection(){
  val ids=setOf("c0","c1")
  assertTrue(PlanGuard.decision("SELECT","c0","c1",ids,"Laut"))
  assertTrue(PlanGuard.decision("KEEP",null,null,ids,"Laut"))
  assertTrue(PlanGuard.decision("NONE",null,null,ids,"Gelap"))
  assertFalse(PlanGuard.decision("SELECT","c2",null,ids,"Laut"))
  assertFalse(PlanGuard.decision("SELECT","c0","c0",ids,"Laut"))
  assertFalse(PlanGuard.decision("NONE","c0",null,ids,"Laut"))
  assertFalse(PlanGuard.decision("KEEP",null,null,ids,"<html>"))
 }
 @Test fun changedScene(){
  val scene=ByteArray(1024){(it%32*8).toByte()}
  assertTrue(PlanGuard.same(scene,scene.clone()))
  assertFalse(PlanGuard.same(scene,ByteArray(scene.size){scene[(it+4)%scene.size]}))
  assertFalse(PlanGuard.same(scene,ByteArray(scene.size)))
 }
}
