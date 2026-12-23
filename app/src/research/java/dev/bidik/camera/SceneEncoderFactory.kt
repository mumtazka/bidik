package dev.bidik.camera

import android.content.Context
import android.graphics.Bitmap
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import org.json.JSONObject
import java.io.File
import java.nio.FloatBuffer
import java.security.MessageDigest

/** Optional local developer-provided model. No network, APK assets or production weights. */
internal object SceneEncoderFactory{
 fun create(context:Context):SceneEncoder?{
  val root=File(context.filesDir,"coach")
  val model=File(root,"encoder.onnx")
  val head=File(root,"rank-head.json")
  if(!model.isFile||model.length() !in 1024..25_000_000||!head.isFile||head.length() !in 1024..1_000_000)return null
  return runCatching{
   val config=JSONObject(head.readText())
   val schema=config.getInt("schema")
   require(schema in 1..2&&config.getInt("channels")==104&&config.getInt("size")==28)
   val weights=config.getJSONArray("weights")
   val digest=MessageDigest.getInstance("SHA-256")
   model.inputStream().use{stream->
    val buffer=ByteArray(65536)
    while(true){val n=stream.read(buffer);if(n<0)break;digest.update(buffer,0,n)}
   }
   val sha=digest.digest().joinToString(""){"%02x".format(it.toInt() and 255)}
   require(sha==config.getString("encoder_sha256"))
   val packed=DoubleArray(weights.length()){weights.getDouble(it)}
   val rank=if(schema==1)RgbRankHead(packed,config.getDouble("bias"),config.optDouble("minimum_gain",0.0))else{
    require(config.getInt("hidden")==24)
    val h=config.getJSONArray("hidden_bias");val o=config.getJSONArray("output_weights")
    RgbRankHead(packed,config.getDouble("bias"),config.optDouble("minimum_gain",0.0),DoubleArray(h.length()){h.getDouble(it)},DoubleArray(o.length()){o.getDouble(it)})
   }
   val env=OrtEnvironment.getEnvironment()
   val session=OrtSession.SessionOptions().use{options->
    options.setIntraOpNumThreads(2)
    options.setInterOpNumThreads(1)
    env.createSession(model.absolutePath,options)
   }
   try{require(session.inputNames==setOf("rgb")&&session.outputNames==setOf("features"));OrtCoach(env,session,rank)}
   catch(e:Exception){session.close();throw e}
  }.getOrNull()
 }
}
private class OrtCoach(private val env:OrtEnvironment,private val session:OrtSession,private val head:RgbRankHead):SceneEncoder{
 override val available=true
 override fun close()=session.close()
 override fun recommend(frame:RgbFrame,subject:ShotBox?,minScale:Float):List<ShotBox>?{
  // Resize once; features are produced by the encoder for all candidate windows.
  val bitmap=Bitmap.createBitmap(frame.pixels,frame.width,frame.height,Bitmap.Config.ARGB_8888)
  val scaled=Bitmap.createScaledBitmap(bitmap,224,224,true)
  val pixels=IntArray(224*224)
  scaled.getPixels(pixels,0,224,0,0,224,224)
  if(scaled!==bitmap)scaled.recycle()
  bitmap.recycle()
  val v=FloatArray(pixels.size*3)
  for(i in pixels.indices){
   val p=pixels[i]
   v[i]=(((p shr 16) and 255)/255f-.485f)/.229f
   v[i+pixels.size]=(((p shr 8) and 255)/255f-.456f)/.224f
   v[i+pixels.size*2]=((p and 255)/255f-.406f)/.225f
  }
  OnnxTensor.createTensor(env,FloatBuffer.wrap(v),longArrayOf(1,3,224,224)).use{input->
   session.run(mapOf("rgb" to input)).use{result->
    val tensor=result[0] as? OnnxTensor?:return null
    val shape=tensor.info.shape
    if(!shape.contentEquals(longArrayOf(1,28,28,104)))return null
    val data=tensor.floatBuffer
    val size=28*28*104
    if(data.remaining()!=size)return null
    val values=DoubleArray(size){data.get().toDouble()}
    if(values.any{!it.isFinite()})return null
    return head.recommend(SpatialPool(104,28,values),subject,minScale=minScale)
   }
  }
 }
}
