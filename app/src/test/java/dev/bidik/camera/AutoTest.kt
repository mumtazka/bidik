package dev.bidik.camera
import org.junit.Test
import org.junit.Assert.*
class AutoTest {
 @Test fun cancelCooldownAndDebounce(){
  val a=Auto()
  for(t in 0L..1900L step 100)assertTrue(a.tick(t,1,true)>0)
  assertEquals(-1,a.tick(2000,1,false))
  for(t in 2100L..4000L step 100)assertTrue(a.tick(t,1,true)>0)
  assertEquals(0,a.tick(4100,1,true))
  assertEquals(-1,a.tick(5100,2,true))
  assertEquals(-1,a.tick(8100,1,true))
  assertEquals(2,a.tick(8100,2,true))
  a.cancel()
  assertEquals(2,a.tick(9900,2,true))
 }
}
