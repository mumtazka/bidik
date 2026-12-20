package dev.bidik.camera

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.Assert.*
import org.json.JSONObject

class RankTest {
 private val device=InstrumentationRegistry.getInstrumentation()
 @Test fun realPhotoParity(){
  val image=device.context.assets.open("food.y").use{it.readBytes()}
  val json=JSONObject(device.targetContext.assets.open("rank8.json").bufferedReader().use{it.readText()})
  val weights=FloatArray(128){json.getJSONArray("weights").getDouble(it).toFloat()}
  val expected=floatArrayOf(0f,.06f,.94f,1f,.06f,0f,1f,.94f,0f,.18f,.82f,1f)
  val times=LongArray(100)
  for(i in times.indices){
   val t=System.nanoTime()
   val actual=Native.scan(image,320,240,floatArrayOf(),weights)
   times[i]=(System.nanoTime()-t)/1000
   assertArrayEquals(expected,actual,.0001f)
  }
  times.sort()
  android.util.Log.i("BidikPerf","golden_scan_us p50=${times[49]} p95=${times[94]} p99=${times[98]}")
  weights[3]=Float.NaN
  assertArrayEquals(Native.scan(image,320,240,floatArrayOf(),floatArrayOf()),Native.scan(image,320,240,floatArrayOf(),weights),.0001f)
 }
 @Test fun translateOccludeRecover(){
  val a=device.context.assets.open("street.y").use{it.readBytes()}
  val b=ByteArray(a.size){i->if(i%320>=21 && i/320<201)a[i+12*320-21] else 0}
  val init=floatArrayOf(1f,0f,0f,0f,.2f,.2f,.8f,.8f)
  val m=requireNotNull(Native.track(a,a,b,320,213,init))
  assertEquals(21f,m[2],.5f);assertEquals(-12f,m[3],.5f)
  assertNull(Native.track(a,b,ByteArray(a.size),320,213,m.copyOf(4)+init.copyOfRange(4,8)))
  assertNotNull(Native.track(a,a,a,320,213,init))
 }
}
