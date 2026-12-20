package dev.bidik.camera

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class VisionAssetTest {
 @Test fun bundledVisionRunsOnFoodWithoutFallback(){
  val device=InstrumentationRegistry.getInstrumentation()
  val assets=device.targetContext.assets
  assumeTrue(assets.list("")?.contains("vision.json")==true)
  val weights=Engine.VISION.load(assets)
  val image=device.context.assets.open("food.y").use{it.readBytes()}
  val scan=Engines({weights}).scan(Engine.VISION,false){Native.scan(image,320,240,floatArrayOf(),it)}
  assertEquals(Engine.VISION,scan?.engine)
  assertTrue(requireNotNull(scan).boxes.isNotEmpty())
 }
}
