package dev.bidik.camera
import android.Manifest
import androidx.test.core.app.ActivityScenario
import androidx.test.rule.GrantPermissionRule
import androidx.lifecycle.Lifecycle
import org.junit.*
import org.junit.Assert.*
import java.nio.ByteBuffer

class CameraTest {
 @get:Rule val permission:GrantPermissionRule=GrantPermissionRule.grant(Manifest.permission.CAMERA)
 @Test fun recreateAndPause(){
  ActivityScenario.launch(MainActivity::class.java).use{scene->
   repeat(20){scene.moveToState(Lifecycle.State.CREATED);scene.moveToState(Lifecycle.State.RESUMED)}
   scene.recreate()
   assertEquals(Lifecycle.State.RESUMED,scene.state)
  }
 }
 @Test fun nativeBridge(){
  val data=ByteArray(320*240){i->((i*37) xor (i shr 3)).toByte()}
  val b=ByteBuffer.allocateDirect(data.size+7)
  b.position(7);b.put(data);b.position(7)
  val meta=intArrayOf(320,240,320,1,0,0,320,240,0,320,240)
  val pixels=Native.luma(b.slice(),meta)
  assertArrayEquals(data,pixels)
  b.limit(b.limit()-1)
  assertNull(Native.luma(b.slice(),meta))
  assertTrue(requireNotNull(Native.scan(data,320,240,floatArrayOf(),floatArrayOf())).isNotEmpty())
  val random=java.util.Random(888)
  random.nextBytes(data)
  val m=Native.track(data,data,data,320,240,floatArrayOf(1f,0f,0f,0f,0f,0f,1f,1f))
  assertNotNull(m);assertEquals(0f,m!![4],0f)
 }
}
