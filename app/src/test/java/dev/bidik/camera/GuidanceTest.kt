package dev.bidik.camera
import org.junit.Test
import org.junit.Assert.*
class GuidanceTest{
 @Test fun debounce(){
  val g=Guidance()
  assertEquals(listOf(1,1,1,1,2,0,3,0),listOf(1,2,1,2,2,0,3,0).map(g::update))
 }
 @Test fun longGapNeedsNewDwell(){
  val s=Stability()
  for(i in 0..10)s.update(i*50L,true)
  assertFalse(s.update(901,true))
  assertFalse(s.update(1101,true))
  assertTrue(s.update(1301,true))
  assertFalse(s.update(1302,false))
 }
}

class CameraOrderTest{
 @Test fun signedEpoch(){
  val c=CameraOrder()
  assertTrue(c.accept(-367991570))
  assertTrue(c.accept(-367958160))
  assertFalse(c.accept(-367958160))
  assertFalse(c.accept(-367991570))
  assertTrue(c.accept(0))
  assertTrue(c.accept(33333))
 }
}
