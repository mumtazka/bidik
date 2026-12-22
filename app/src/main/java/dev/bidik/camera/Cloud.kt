package dev.bidik.camera

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.camera.view.PreviewView
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URI
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.Future
import javax.net.ssl.HttpsURLConnection
import kotlin.math.abs
import kotlin.math.roundToInt

internal object PlanGuard {
 fun valid(rect:FloatArray,limit:Float):Boolean {
  if(rect.size!=4||!rect.all{it in 0f..1f}||!limit.isFinite())return false
  val w=rect[2]-rect[0]
  val h=rect[3]-rect[1]
  return w>=0.05f && h>=0.05f && abs(w-h)<0.002f && minOf(w,h)*limit>=0.9999f
 }
 fun same(a:ByteArray,b:ByteArray):Boolean {
  if(a.isEmpty()||a.size!=b.size)return false
  var changed=0
  var total=0
  for(i in a.indices){
   val d=abs((a[i].toInt() and 255)-(b[i].toInt() and 255))
   if(d>25)changed++
   total+=d
  }
  return total<a.size*8 && changed*16<a.size
 }
 fun decision(d:String,b:String?,alt:String?,ids:Set<String>,label:String):Boolean {
  if(label.isBlank()||label.length>48||label.any{it.isISOControl()||it in "<>"||Character.getType(it)==Character.FORMAT.toInt()})return false
  return when(d){
   "SELECT" -> b!=null && b in ids && (alt==null || alt in ids && alt!=b)
   "KEEP","NONE" -> b==null && alt==null
   else -> false
  }
 }
}

// Incremented on the UI thread only. The network worker can only read it.
internal class ScanEpoch {
 @Volatile private var id=0L
 val current:Long get()=id
 fun invalidate(){id++}
 fun fresh(ticket:Long,elapsed:Long)=ticket==id && elapsed in 0L until 7000L
}

internal class Cloud {
 private class Config(val host:URI,val token:String)
 private var config:Config?=null
 private val main=Handler(Looper.getMainLooper())
 private val io=Executors.newSingleThreadExecutor()
 private val epoch=ScanEpoch()
 @Volatile private var connection:HttpsURLConnection?=null
 private var running:Future<*>?=null
 fun cancel(){
  epoch.invalidate()
  running?.cancel(true)
  running=null
  connection?.let { c -> Thread { c.disconnect() }.start() }
  connection=null
 }
 fun close(){cancel();config=null;io.shutdownNow()}

 fun settings(a:Activity){
  val en=Locale.getDefault().language!="in" && Locale.getDefault().language!="id"
  val address=EditText(a).apply{hint="https://…";setText(config?.host?.toString().orEmpty());isSingleLine=true}
  val token=EditText(a).apply{
   hint=if(en)"Session token" else "Token sesi"
   inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
   importantForAutofill=EditText.IMPORTANT_FOR_AUTOFILL_NO
   isSaveEnabled=false
  }
  val fields=LinearLayout(a).apply{orientation=LinearLayout.VERTICAL;addView(address);addView(token)}
  AlertDialog.Builder(a).setTitle(if(en)"Online AI · experimental" else "AI daring · eksperimen")
   .setMessage(if(en)"Each sparkle tap sends one reduced viewfinder image and crop options to your trusted Bidik server and OpenAI. No GPS or video. Data retention may apply. Use only with permission and approved costs. Manual mode stays offline. Consent lasts this session."
    else "Setiap ketukan bintang mengirim satu gambar kecil dari kamera dan pilihan potongan ke server Bidik tepercaya Anda dan OpenAI. Tanpa GPS atau video. Data bisa disimpan penyedia. Gunakan dengan izin dan biaya yang disetujui. Mode manual tetap luring. Izin berlaku untuk sesi ini.")
   .setView(fields).setNegativeButton(android.R.string.cancel,null)
   .setNeutralButton(if(en)"Offline" else "Luring"){_,_->cancel();config=null}
   .setPositiveButton(if(en)"I agree" else "Setuju"){_,_->
    cancel()
    config=runCatching{
     val url=URI(address.text.toString().trim())
     require(url.scheme=="https" && url.host!=null && url.userInfo==null && url.query==null && url.fragment==null && url.path in listOf("","/"))
     val key=token.text.toString().trim()
     require(key.matches(Regex("[a-fA-F0-9]{32}")))
     Config(url,key)
    }.getOrNull()
    if(config==null) Toast.makeText(a,if(en)"Invalid server or session" else "Server atau sesi tidak valid",Toast.LENGTH_SHORT).show()
   }.show()
 }

 private fun luma(bitmap:Bitmap,w:Int,h:Int):ByteArray {
  val small=Bitmap.createScaledBitmap(bitmap,w,h,true)
  val p=IntArray(w*h)
  small.getPixels(p,0,w,0,0,w,h)
  if(small!==bitmap)small.recycle()
  return ByteArray(p.size){i->
   val c=p[i]
   ((77*((c shr 16) and 255)+150*((c shr 8) and 255)+29*(c and 255)) shr 8).toByte()
  }
 }
 private fun post(cfg:Config,id:String,meta:JSONObject,jpeg:ByteArray,ticket:Long):JSONObject {
  val c=cfg.host.resolve("/v1/shot-plans").toURL().openConnection() as HttpsURLConnection
  connection=c
  try{
   check(ticket==epoch.current)
   c.instanceFollowRedirects=false
   c.requestMethod="POST"
   c.connectTimeout=2500;c.readTimeout=6000;c.doOutput=true
   c.setRequestProperty("Authorization","Bearer "+cfg.token)
   c.setRequestProperty("Content-Type","multipart/form-data; boundary=$id")
   val head=("--$id\r\nContent-Disposition: form-data; name=\"metadata\"\r\nContent-Type: application/json\r\n\r\n$meta\r\n"+
    "--$id\r\nContent-Disposition: form-data; name=\"image\"; filename=\"scene.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n").toByteArray()
   val end="\r\n--$id--\r\n".toByteArray()
   c.setFixedLengthStreamingMode(head.size+jpeg.size+end.size)
   c.outputStream.use{check(ticket==epoch.current);it.write(head);it.write(jpeg);it.write(end)}
   require(c.responseCode==200 && c.getHeaderField("X-Bidik-Replay")==null)
   val bytes=ByteArrayOutputStream()
   c.inputStream.use{input->
    val buffer=ByteArray(1024)
    while(true){
     val n=input.read(buffer)
     if(n<0)break
     require(bytes.size()+n<=4096)
     bytes.write(buffer,0,n)
    }
   }
   return JSONObject(bytes.toString("UTF-8"))
  }finally{c.disconnect();connection=null}
 }

 fun scan(a:Activity,preview:PreviewView,zoomRef:Float,zoomMin:Float,zoomMax:Float,done:(String,FloatArray?,String)->Unit):Boolean {
  val cfg=config?:return false
  if(a.isFinishing || zoomRef !in zoomMin..zoomMax || zoomMin<=0 || !zoomMax.isFinite())return false
  cancel()
  val source=runCatching{preview.bitmap}.getOrNull()?:return false
  val ticket=epoch.current
  val start=SystemClock.elapsedRealtime()
  main.postDelayed({if(ticket==epoch.current){cancel();done("FALLBACK",null,"")}},7000)
  running=io.submit {
   try{
    val scale=minOf(1f,1024f/maxOf(source.width,source.height))
    val w=(source.width*scale).roundToInt()
    val h=(source.height*scale).roundToInt()
    val bitmap=Bitmap.createScaledBitmap(source,w,h,true)
    val scene=luma(bitmap,64,48)
    val factor=320f/maxOf(w,h)
    val sw=(w*factor).roundToInt()
    val sh=(h*factor).roundToInt()
    val y=luma(bitmap,sw,sh)
    val limit=zoomMax/zoomRef
    val raw=requireNotNull(Native.candidates(y,sw,sh,floatArrayOf(),limit))
    require(raw.size%4==0)
    val crops=JSONArray()
    val boxes=mutableMapOf<String,FloatArray>()
    for(i in raw.indices step 4){
     val r=raw.copyOfRange(i,i+4)
     if(!PlanGuard.valid(r,limit)||boxes.values.any{it.contentEquals(r)})continue
     val key="c"+boxes.size
     boxes[key]=r
     crops.put(JSONObject().put("id",key).put("rect",JSONArray(listOf(r[0],r[1],r[2]-r[0],r[3]-r[1]))))
    }
    require(boxes.size in 2..10 && boxes.values.any{it.contentEquals(floatArrayOf(0f,0f,1f,1f))})
    val id=UUID.randomUUID().toString()
    val frame=start.toString()
    val meta=JSONObject().put("requestId",id).put("frameId",frame).put("locale",Locale.getDefault().toLanguageTag())
     .put("sourcePx",JSONArray(listOf(w,h))).put("outputAspect",w.toDouble()/h)
     .put("zoomRef",zoomRef.toDouble()).put("zoomRange",JSONArray(listOf(zoomMin,zoomMax)))
     .put("allowedCandidates",crops).put("qualityFlags",JSONArray(if(y.map{it.toInt() and 255}.average()<55)listOf("dark") else emptyList<String>()))
    val out=ByteArrayOutputStream()
    require(bitmap.compress(Bitmap.CompressFormat.JPEG,88,out)&&out.size()<=2_000_000)
    if(bitmap!==source)bitmap.recycle()
    val res=post(cfg,id,meta,out.toByteArray(),ticket)
    require(res.length()==7 && res.get("schemaVersion")==1 && res.get("requestId")==id && res.get("frameId")==frame)
    fun nullable(key:String):String?=res.get(key).let{if(it===JSONObject.NULL)null else it as String}
    val d=res.get("decision") as String
    val label=res.get("label") as String
    val best=nullable("bestId")
    require(PlanGuard.decision(d,best,nullable("alternateId"),boxes.keys,label))
    val box=best?.let{boxes[it]}
    main.post{
     if(ticket==epoch.current){
      val current=runCatching{preview.bitmap}.getOrNull()
      val good=current!=null && epoch.fresh(ticket,SystemClock.elapsedRealtime()-start) && PlanGuard.same(scene,luma(current,64,48))
      epoch.invalidate()
      current?.recycle()
      if(good)done(d,box,label) else done("FALLBACK",null,"")
     }
    }
   }catch(_:Exception){main.post{if(ticket==epoch.current){epoch.invalidate();done("FALLBACK",null,"")}}}
   finally{source.recycle()}
  }
  return true
 }
}
