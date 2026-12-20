package dev.bidik.camera

import android.content.res.AssetManager
import org.json.JSONObject
import kotlin.math.abs

internal enum class Engine(val label:Int,val count:Int,val schema:Int,val file:String){
 LITE(R.string.lite,0,0,""),
 RANK8(R.string.rank8,128,2,"rank8.json"),
 VISION(R.string.vision,512,3,"vision.json");

 fun load(assets:AssetManager):FloatArray{
  if(this==LITE)return floatArrayOf()
  val model=JSONObject(assets.open(file).bufferedReader().use{it.readText()})
  val a=model.getJSONArray("weights")
  require(model.getInt("schema")==schema && a.length()==count)
  val weights=FloatArray(count){a.getDouble(it).toFloat()}
  require(valid(weights))
  if(this==VISION)require(Native.faces(assets.open("face.bin").use{it.readBytes()}))
  return weights
 }

 fun valid(data:FloatArray)=data.size==count && data.all{abs(it)<100f} &&
  (this==LITE || data.any{it!=0f})
}

internal data class Scan(val boxes:FloatArray,val engine:Engine)

// Confined to CameraX's single analysis executor. A late synchronous JNI result
// can be discarded safely, whereas cancelling native work would race its buffers.
internal class Engines(private val load:(Engine)->FloatArray,private val now:()->Long=System::nanoTime){
 private val cache=mutableMapOf<Engine,FloatArray>()
 private val blocked=mutableSetOf<Engine>()
 fun scan(requested:Engine,constrained:Boolean,infer:(FloatArray)->FloatArray?):Scan?{
  val preferred=if(constrained)Engine.LITE else requested
  for(index in preferred.ordinal downTo 0){
   val model=Engine.values()[index]
   if(model in blocked)continue
   val start=now()
   try{
    val data=cache.getOrPut(model){load(model).also{require(model.valid(it))}}
    if(model==Engine.LITE || now()-start<300_000_000L){
     val boxes=infer(data)
     if(boxes!=null && (model==Engine.LITE || now()-start<300_000_000L)){
      require(boxes.size%4==0)
      for(i in boxes.indices step 4){
       require(boxes[i]>=0 && boxes[i+1]>=0 && boxes[i+2]<=1 && boxes[i+3]<=1)
       require(boxes[i]<boxes[i+2] && boxes[i+1]<boxes[i+3])
      }
      return Scan(boxes,model)
     }
    }
   }catch(_:OutOfMemoryError){
    cache.clear()
    blocked.add(Engine.RANK8)
   }catch(_:Exception){
    // Corrupt or missing asset. Fall back only for this camera session.
   }
   if(model!=Engine.LITE)blocked.add(model)
  }
  return null
 }
}
