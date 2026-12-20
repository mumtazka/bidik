package dev.bidik.camera
import org.junit.Test
import org.junit.Assert.*
class StabilityTest {
 @Test fun readyRequiresDwell(){
  val state=Stability()
  for(t in 0L..350L step 50)assertFalse(state.update(t,true))
  assertTrue(state.update(400,true))
  assertFalse(state.update(420,false))
  assertFalse(state.update(450,true))
 }
 @Test fun rejectGaps(){
  val state=Stability()
  for(t in listOf(0L,150L,355L,450L,450L,900L))assertFalse(state.update(t,true))
 }
}
