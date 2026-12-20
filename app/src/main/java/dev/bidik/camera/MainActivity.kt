package dev.bidik.camera
import androidx.core.net.toUri

import android.Manifest
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.app.AlertDialog
import android.content.*
import android.content.pm.*
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.util.Size
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.core.resolutionselector.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.*
import java.util.concurrent.Executors
import kotlin.math.*

class MainActivity:ComponentActivity(){
 private val hasVision by lazy{assets.list("")?.contains(Engine.VISION.file)==true}
 private fun engine():Engine{
  val saved=prefs.getString("engine",null)
  return when {
   saved!=null->Engine.values().firstOrNull{it.name==saved}?:Engine.LITE
   prefs.contains("rank8")->if(prefs.getBoolean("rank8",false))Engine.RANK8 else Engine.LITE
   hasVision&&packageName.endsWith(".research")->Engine.VISION
   else->Engine.LITE
  }
 }
 private val lab by lazy{packageName.substringAfterLast('.') in setOf("qa","debug","research")}
 private val sensors by lazy{getSystemService(SensorManager::class.java)}
 @Volatile private var motionUntil=0L
 private val gyro=object:SensorEventListener{
  override fun onAccuracyChanged(sensor:Sensor?,accuracy:Int){}
  override fun onSensorChanged(e:SensorEvent){
   val v=e.values
   if(req!=null && v[0]*v[0]+v[1]*v[1]+v[2]*v[2]>0.015f)motionUntil=SystemClock.elapsedRealtime()+120
  }
 }
 private val prefs by lazy{getSharedPreferences("camera",0)}
 private val recentPhoto=SharedPreferences.OnSharedPreferenceChangeListener{store,key->
  // A JPEG may finish while Android is recreating the Activity for rotation.
  if(key=="last"&&::thumb.isInitialized)store.getString("last",null)?.let{thumbnail(it.toUri())}
 }
 private val main by lazy{ContextCompat.getMainExecutor(this)}
 private val analysis=Executors.newSingleThreadExecutor()
 private val lime=0xffc4f579.toInt()
 private val ink=0xff111514.toInt()
 private val landscape get()=resources.configuration.orientation==Configuration.ORIENTATION_LANDSCAPE
 private lateinit var root:LinearLayout
 private lateinit var preview:PreviewView
 private lateinit var markers:Overlay
 private lateinit var status:TextView
 private lateinit var actions:LinearLayout
 private lateinit var top:LinearLayout
 private lateinit var thumb:ImageButton
 private lateinit var shutter:Button
 private lateinit var zoomButton:Button
 private var camera:androidx.camera.core.Camera?=null
 private var capture:ImageCapture?=null
 private var provider:ProcessCameraProvider?=null
 private var session=0L
 private var retries=0
 private fun detachObservers(){
  camera?.cameraInfo?.cameraState?.removeObservers(this)
  if(::preview.isInitialized)preview.previewStreamState.removeObservers(this)
 }
 private var sequence=0L
 private var scanStarted=0L
 @Volatile private var req:Request?=null
 @Volatile private var saving=false
 @Volatile private var pending=false
 @Volatile private var slow=false
 private var guide=false
 private var supported=false
 private var manual=false
 private var size=0.4f
 private var zoom=1f
 private var zoomTicket=0
 private var last:Uri?=null
 private var exporting:Uri?=null
 private val auto=Auto()
 private var optIn=false
 private var vibrated=false
 private var dialog:AlertDialog?=null
 private val power by lazy{getSystemService(PowerManager::class.java)}
 private val permission=registerForActivityResult(ActivityResultContracts.RequestPermission()){showCamera()}
 private val save=registerForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg")){dest->
  val from=exporting
  if(dest!=null&&from!=null)Photos.io.execute{
   val ok=runCatching{requireNotNull(contentResolver.openInputStream(from)).use{input->requireNotNull(contentResolver.openOutputStream(dest)).use{input.copyTo(it)}}}.isSuccess
   runOnUiThread{toast(if(ok)R.string.saved else R.string.error)}
  }
 }
 private fun dp(n:Int)=(n*resources.displayMetrics.density).roundToInt()
 private fun toast(id:Int)=Toast.makeText(this,id,Toast.LENGTH_SHORT).show()
 private fun row()=LinearLayout(this).apply{gravity=Gravity.CENTER}
 private fun bar(v:View)=HorizontalScrollView(this).apply{isFillViewport=true;isHorizontalScrollBarEnabled=false;addView(v)}
 private fun button(label:String,action:()->Unit)=Button(this).apply{
  text=label;isAllCaps=false;setTextColor(0xfff2f6f2.toInt());textSize=13f;typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
  minWidth=dp(48);minimumWidth=dp(48);minHeight=dp(48)
  val pad=dp(if(landscape||resources.configuration.screenWidthDp<=320)5 else 8)
  setPadding(pad,0,pad,0)
  val emphasis=label==getString(R.string.scan)||label==getString(R.string.lock)||label==getString(R.string.allow)
  if(emphasis)setTextColor(ink)
  val bg=GradientDrawable().apply{cornerRadius=dp(24).toFloat();setColor(if(emphasis)lime else 0xff202725.toInt())}
  background=android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x40888888),bg,null)
  setOnClickListener{action()}
 }
 private fun button(id:Int,action:()->Unit)=button(getString(id),action)
 private fun LinearLayout.add(v:View){addView(v,LinearLayout.LayoutParams(-2,-2).apply{setMargins(dp(2),0,dp(2),0)})}
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  exporting=savedInstanceState?.getString("export")?.let(Uri::parse)
  guide=prefs.getBoolean("guide",false)
  WindowCompat.setDecorFitsSystemWindows(window,false)
  root=row().apply{orientation=if(landscape)LinearLayout.HORIZONTAL else LinearLayout.VERTICAL;setBackgroundColor(ink)}
  setContentView(root)
  ViewCompat.setOnApplyWindowInsetsListener(root){view,insets->
   val p=insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
   view.setPadding(p.left,p.top,p.right,p.bottom);insets
  }
  onBackPressedDispatcher.addCallback(this@MainActivity){
   if(req!=null||(::markers.isInitialized&&markers.box!=null))clear() else finish()
  }
 }
 override fun onSaveInstanceState(outState:Bundle){outState.putString("export",exporting?.toString());super.onSaveInstanceState(outState)}
 override fun onResume(){super.onResume();retries=0
  prefs.registerOnSharedPreferenceChangeListener(recentPhoto)
  sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let{sensors.registerListener(gyro,it,SensorManager.SENSOR_DELAY_GAME)}
  showCamera()}
 override fun onPause(){
  if(::status.isInitialized)status.removeCallbacks(stale).also{status.removeCallbacks(expire)}
  prefs.unregisterOnSharedPreferenceChangeListener(recentPhoto)
  sensors.unregisterListener(gyro)
  optIn=false;auto.cancel();session++;req=null;pending=false;zoomTicket++
  dialog?.dismiss();detachObservers();provider?.unbindAll();camera=null;capture=null
  super.onPause()
 }
 override fun onDestroy(){analysis.shutdown();super.onDestroy()}
 private fun showCamera(){
  if(isFinishing||isDestroyed)return
  if(::status.isInitialized)status.removeCallbacks(stale).also{status.removeCallbacks(expire)}
  auto.cancel();pending=false;zoomTicket++;supported=false
  detachObservers()
  val token=++session
  provider?.unbindAll();camera=null;capture=null;req=null;zoom=1f;manual=false
  root.removeAllViews()
  if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){
   val denied=prefs.getBoolean("asked",false)&&!shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)
   val column=row().apply{orientation=LinearLayout.VERTICAL;setPadding(dp(28),0,dp(28),0)}
   column.add(TextView(this).apply{setText(R.string.permission);textSize=18f;gravity=Gravity.CENTER;setPadding(0,0,0,dp(24))})
   column.add(button(if(denied)R.string.settings else R.string.allow){
    if(denied)startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,"package:$packageName".toUri()))
    else{prefs.edit().putBoolean("asked",true).apply();permission.launch(Manifest.permission.CAMERA)}
   })
   root.addView(ScrollView(this).apply{isFillViewport=true;addView(column)},-1,-1)
   return
  }
  preview=PreviewView(this).apply{scaleType=PreviewView.ScaleType.FILL_CENTER;contentDescription=getString(R.string.viewfinder)}
  markers=Overlay(this).apply{grid=prefs.getBoolean("grid",false)}
  val area=FrameLayout(this)
  val frame=FrameLayout(this).apply{addView(preview);addView(markers)}
  area.addView(frame,FrameLayout.LayoutParams(1,1,Gravity.CENTER))
  top=row().apply{minimumHeight=dp(48)};actions=row()
  val panel=row().apply{orientation=LinearLayout.VERTICAL}
  root.addView(area,if(landscape)LinearLayout.LayoutParams(0,-1,1f) else LinearLayout.LayoutParams(-1,0,1f))
  if(!landscape)root.addView(bar(top),0,LinearLayout.LayoutParams(-1,-2))
  else panel.addView(bar(top),-1,-2)
  status=TextView(this).apply{gravity=Gravity.CENTER;textSize=15f;setTextColor(lime);accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE;minHeight=dp(30)}
  panel.addView(status,-1,-2)
  panel.addView(bar(actions),-1,dp(62))
  val bottom=row()
  thumb=ImageButton(this).apply{
   contentDescription=getString(R.string.review)
   background=GradientDrawable().apply{cornerRadius=dp(14).toFloat();setColor(0xff2e3633.toInt())}
   setPadding(0,0,0,0);clipToOutline=true;scaleType=ImageView.ScaleType.CENTER_CROP
   setOnClickListener{review()};visibility=View.INVISIBLE
  }
  shutter=button(""){shoot()}.apply{
   contentDescription=getString(R.string.shutter)
   val ring=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(ink);setStroke(dp(2),Color.WHITE)}
   val disc=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(0xfff2f6f2.toInt())}
   background=android.graphics.drawable.LayerDrawable(arrayOf(ring,disc)).apply{setLayerInset(1,dp(6),dp(6),dp(6),dp(6))}
   isEnabled=false
  }
  zoomButton=button("1×"){zoomTo(1f)}.apply{contentDescription=getString(R.string.zoom)}
  bottom.addView(thumb,dp(52),dp(52))
  bottom.addView(shutter,LinearLayout.LayoutParams(dp(72),dp(72)).apply{setMargins(dp(15),dp(4),dp(15),dp(6))})
  bottom.addView(zoomButton,dp(64),dp(52))
  panel.addView(bottom,-1,-2)
  root.addView(ScrollView(this).apply{isFillViewport=landscape;addView(panel)},if(landscape)min(dp(290),resources.displayMetrics.widthPixels/2) else -1,if(landscape)-1 else -2)
  prefs.getString("last",null)?.let{thumbnail(it.toUri())}
  gestures()
  area.addOnLayoutChangeListener{_,left,up,right,bottom,_,_,_,_->
   val ratio=if(landscape)4f/3 else 3f/4
   val fw=min(right-left,((bottom-up)*ratio).roundToInt())
   if(fw>0&&fw!=frame.layoutParams.width){
    frame.layoutParams=FrameLayout.LayoutParams(fw,(fw/ratio).roundToInt(),Gravity.CENTER)
   }
  }
  area.doOnLayout {
   val ratio=if(landscape)4f/3 else 3f/4
   val fw=min(it.width,(it.height*ratio).roundToInt())
   frame.layoutParams=FrameLayout.LayoutParams(fw,(fw/ratio).roundToInt(),Gravity.CENTER)
   frame.doOnLayout{
    if(session==token){
     val future=ProcessCameraProvider.getInstance(this)
     future.addListener({if(token==session)runCatching{provider=future.get();bind(token)}.onFailure{unavailable()}},main)
    }
   }
  }
 }
 private fun unavailable(){
  val failed=++session
  detachObservers()
  optIn=false;pending=false;zoomTicket++;supported=false
  camera=null;capture=null;shutter.isEnabled=false
  top.removeAllViews();clear(R.string.busy)
  actions.add(button(R.string.retry){retries=0;showCamera()})
  // Post rebind outside CameraX state dispatch. Never replay a shutter event.
  if(retries++==0)root.postDelayed({if(session==failed)showCamera()},1200)
 }
 private fun bind(token:Long){
  val p=requireNotNull(provider)
  val rotation=preview.display.rotation
  if(lab)preview.previewStreamState.observe(this){if(session==token)android.util.Log.i("BidikPerf","preview=$it uptime=${SystemClock.elapsedRealtime()}")}
  val view=Preview.Builder().setTargetRotation(rotation).build().also{it.setSurfaceProvider(preview.surfaceProvider)}
  val photo=ImageCapture.Builder().setTargetRotation(rotation).setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build()
  for(width in listOf(640,320,0)){
   val group=UseCaseGroup.Builder().setViewPort(requireNotNull(preview.viewPort)).addUseCase(view).addUseCase(photo)
   if(width!=0){
    val stream=ImageAnalysis.Builder().setTargetRotation(rotation).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
     .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(ResolutionStrategy(Size(width,width*3/4),ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build()).build()
    val pipe=Pipeline(if(landscape)320 else 240,if(landscape)240 else 320,Engines({it.load(assets)}),lab)
    val latest=java.util.concurrent.atomic.AtomicReference<Result?>()
    var lastStamp=0L
    var powerCheck=0L
    var constrained=false
    stream.setAnalyzer(analysis){proxy->
     val request=req
     try{
      if(lab){
       val stamp=proxy.imageInfo.timestamp
       android.util.Log.i("BidikPerf","analysis_ns=$stamp delta_ns=${if(lastStamp==0L)0L else stamp-lastStamp}")
       lastStamp=stamp
      }
      if(request!=null&&!saving){
       val tick=SystemClock.elapsedRealtime()
       if(tick>=powerCheck){
        constrained=power.isPowerSaveMode || (Build.VERSION.SDK_INT>=29&&power.currentThermalStatus>=PowerManager.THERMAL_STATUS_MODERATE)
        powerCheck=tick+1000
       }
       val result=pipe.process(proxy,request,pending,slow||constrained,tick<motionUntil)
       if(result!=null && latest.getAndSet(result)==null)runOnUiThread{
        val fresh=latest.getAndSet(null)
        if(session==token&&fresh!=null&&req?.id==fresh.id)render(fresh)
       }
      }
     } catch(e:Exception){runOnUiThread{if(token==session&&request!=null&&req?.id==request.id)clear(R.string.poor)}}
     finally{proxy.close()}
    }
    group.addUseCase(stream)
   }
   try{
    val cam=p.bindToLifecycle(this,CameraSelector.DEFAULT_BACK_CAMERA,group.build())
    camera=cam;capture=photo;supported=width!=0
    if(!supported)guide=false
    slow=prefs.getBoolean("slow",false)
    shutter.isEnabled=true
    photo.flashMode=if(cam.cameraInfo.hasFlashUnit())prefs.getInt("flash",ImageCapture.FLASH_MODE_OFF) else ImageCapture.FLASH_MODE_OFF
    toolbar();clear(if(supported)0 else R.string.noanalysis)
    cam.cameraInfo.cameraState.observe(this){state->
     if(session==token&&state.error!=null){
      android.util.Log.w("BidikCamera","Camera state error ${state.error?.code}")
      unavailable()
     }
    }
    return
   }catch(e:IllegalArgumentException){p.unbindAll()}
  }
  unavailable()
 }
 private fun toolbar(){
  top.removeAllViews()
  val cam=camera?:return
  if(cam.cameraInfo.hasFlashUnit()){
   val photo=capture?:return
   val labels=intArrayOf(R.string.automatic,R.string.on,R.string.off)
   top.add(button(getString(R.string.flash)+" · "+getString(labels[photo.flashMode])){
    photo.flashMode=(photo.flashMode+1)%3
    prefs.edit().putInt("flash",photo.flashMode).apply();toolbar()
   })
  }
  top.add(TextView(this).apply{text=getString(R.string.brand);letterSpacing=0.18f;setTextColor(lime);textSize=13f;typeface=Typeface.DEFAULT_BOLD})
  top.add(TextView(this).apply{text=if(landscape)"4:3" else "3:4";setPadding(dp(8),0,dp(8),0)})
  top.add(button(R.string.settings){settings()})
 }
 private fun settings(){
  clear()
  val col=row().apply{orientation=LinearLayout.VERTICAL;setPadding(dp(20),0,dp(20),0)}
  val options=RadioGroup(this)
  val selected=engine()
  for(model in Engine.values()){
   if(model==Engine.VISION&&!hasVision)continue
   options.addView(RadioButton(this).apply{
    id=View.generateViewId();setText(model.label);minHeight=dp(48)
    isChecked=model==selected
    setOnClickListener{prefs.edit().putString("engine",model.name).apply()}
   },-1,-2)
  }
  col.addView(options,-1,-2)
  for((key,label) in listOf("grid" to R.string.grid,"slow" to R.string.economy,"haptic" to R.string.haptic)){
   col.addView(CheckBox(this).apply{
    setText(label);minHeight=dp(48);isChecked=prefs.getBoolean(key,key=="haptic")
    setOnCheckedChangeListener{_,v->
     prefs.edit().putBoolean(key,v).apply()
     if(key=="grid"){markers.grid=v;markers.invalidate()}
     if(key=="slow")slow=v
    }
   },-1,-2)
  }
  if(packageName.endsWith(".qa")||packageName.endsWith(".debug")){
   col.addView(CheckBox(this).apply{
    setText(R.string.autoshot);minHeight=dp(48);isChecked=optIn
    setOnCheckedChangeListener{_,value->optIn=value;auto.cancel()}
   },-1,-2)
  }
  val state=camera?.cameraInfo?.exposureState
  if(state!=null&&state.isExposureCompensationSupported){
   col.add(TextView(this).apply{setText(R.string.exposure)})
   col.addView(SeekBar(this).apply{
    contentDescription=getString(R.string.exposure);min=state.exposureCompensationRange.lower;max=state.exposureCompensationRange.upper
    progress=state.exposureCompensationIndex
    setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
     override fun onProgressChanged(v:SeekBar,p:Int,from:Boolean){if(from)camera?.cameraControl?.setExposureCompensationIndex(p)}
     override fun onStartTrackingTouch(v:SeekBar){}
     override fun onStopTrackingTouch(v:SeekBar){}
    })
   },-1,dp(48))
  }
  col.add(TextView(this).apply{setText(R.string.help);setTextColor(0xffbec8c4.toInt());setLineSpacing(dp(3).toFloat(),1f)})
  dialog=AlertDialog.Builder(this).setTitle(R.string.engine)
   .setView(ScrollView(this).apply{addView(col)}).setPositiveButton(android.R.string.ok,null).show().apply{
    window?.setBackgroundDrawable(android.graphics.drawable.InsetDrawable(
     GradientDrawable().apply{setColor(0xff1b2220.toInt());cornerRadius=dp(24).toFloat()},dp(12)))
   }
 }
 private fun message(id:Int){
  val s=if(id==0)"" else getString(id)
  if(status.text.toString()!=s)status.text=s
 }
 private fun clear(text:Int=0){
  auto.cancel();status.removeCallbacks(stale).also{status.removeCallbacks(expire)};req=null;manual=false;vibrated=false;markers.box=null;markers.quad=null;markers.invalidate()
  actions.removeAllViews();message(text)
  if(supported){
   actions.add(button(if(guide)R.string.photo else R.string.guide){
    guide=!guide;prefs.edit().putBoolean("guide",guide).apply();clear()
   })
   actions.add(button(R.string.scan){start(null,null)})
   if(guide){
    actions.add(button(R.string.manual){edit(true,0.5f,0.5f)})
    actions.add(button(R.string.subject){edit(false,0.5f,0.5f)})
   }
  }
 }
 private fun edit(frame:Boolean,x:Float,y:Float){
  if(!supported)return
  guide=true;clear(R.string.adjust);manual=frame;size=if(frame)0.76f else 0.4f
  move(x,y);actions.removeAllViews()
  actions.add(button(if(frame)R.string.lock else R.string.scan){
   val box=markers.box?.clone()
   if(frame)start(null,box)else start(box,null)
  })
  for((name,delta) in listOf("−" to -0.08f,"+" to 0.08f)){
   actions.add(button(name){resize(delta)}.apply{contentDescription=getString(if(delta<0)R.string.smaller else R.string.larger)})
  }
  actions.add(button(R.string.cancel){clear()})
  for((i,label) in listOf(R.string.left,R.string.right,R.string.up,R.string.down).withIndex()){
   actions.add(button(label){
    val r=markers.box?:return@button
    move((r[0]+r[2])/2+floatArrayOf(-0.05f,0.05f,0f,0f)[i],(r[1]+r[3])/2+floatArrayOf(0f,0f,-0.05f,0.05f)[i])
   })
  }
 }
 private fun resize(delta:Float){
  val r=markers.box?:return
  size=(size+delta).coerceIn(if(manual)0.52f else 0.12f,1f)
  move((r[0]+r[2])/2,(r[1]+r[3])/2)
 }
 private fun move(x:Float,y:Float){
  val l=(x-size/2).coerceIn(0f,1f-size);val t=(y-size/2).coerceIn(0f,1f-size)
  markers.box=floatArrayOf(l,t,l+size,t+size);markers.invalidate()
 }
 private fun start(subject:FloatArray?,box:FloatArray?){
  clear(R.string.hold)
  actions.removeAllViews();actions.add(button(R.string.cancel){clear()})
  scanStarted=SystemClock.elapsedRealtime()
  req=Request(++sequence,subject,box,engine=engine());status.postDelayed(stale,1300)
 }
 private val expire=Runnable{if(req!=null)clear(R.string.lost)}
 private val stale=Runnable{
  if(req!=null){
   auto.cancel();markers.quad=null;markers.invalidate();message(R.string.hold)
   status.removeCallbacks(expire);status.postDelayed(expire,1800)
  }
 }
 private fun render(result:Result){
  val current=req?:return
  if(result.message==R.string.lost||result.message==R.string.poor){clear(result.message);return}
  if(result.choices!=null && SystemClock.elapsedRealtime()-result.at>900){clear(R.string.lost);return}
  if(result.choices==null && SystemClock.elapsedRealtime()-result.at>200){
   auto.cancel();markers.quad=null;markers.invalidate();message(R.string.hold);return
  }
  if(result.choices!=null){
   if(lab)android.util.Log.i("BidikPerf","tap_ms=${SystemClock.elapsedRealtime()-scanStarted}")
   actions.removeAllViews()
   result.choices.forEachIndexed{i,(bm,label)->
    val v=ImageButton(this).apply{
     if(android.animation.ValueAnimator.areAnimatorsEnabled()){
      alpha=0f;translationY=dp(5).toFloat()
      animate().alpha(1f).translationY(0f).setStartDelay(i*30L).setDuration(130).start()
     }
     setImageBitmap(bm);scaleType=ImageView.ScaleType.FIT_CENTER;setPadding(dp(3),dp(3),dp(3),dp(3))
     background=GradientDrawable().apply{cornerRadius=dp(9).toFloat();setColor(0xff242b29.toInt());if(i==0)setStroke(dp(1),lime)}
     contentDescription=getString(label)+" "+(i+1)
     setOnClickListener{
      req=current.copy(selected=i);status.postDelayed(stale,250);message(R.string.hold)
      actions.removeAllViews();actions.add(button(R.string.cancel){clear()});actions.add(button(R.string.scan){start(current.subject,null)})
     }
    }
    actions.addView(v,LinearLayout.LayoutParams(dp(if(landscape)60 else 66),dp(60)).apply{setMargins(dp(2),0,dp(2),0)})
   }
   actions.add(button(R.string.cancel){clear()})
  }
  markers.update(result.quad,result.message)
  val hint=if(result.message==R.string.zin&&zoom>=(camera?.cameraInfo?.zoomState?.value?.maxZoomRatio?:1f))R.string.limit else result.message
  if(result.choices!=null){
   status.text=getString(R.string.source,getString(hint),getString(result.engine.label))
   if(current.engine!=result.engine)toast(R.string.fallback)
  }else message(if(pending)R.string.hold else hint)
  status.removeCallbacks(stale).also{status.removeCallbacks(expire)}
  if(current.manual!=null||current.selected>=0)status.postDelayed(stale,max(1L,250-(SystemClock.elapsedRealtime()-result.at)))
  if(optIn){
   val left=auto.tick(result.at,result.id,!pending&&hint==R.string.ready&&lifecycle.currentState==androidx.lifecycle.Lifecycle.State.RESUMED)
   if(left==0){shoot();return}
   if(left>0)status.text=getString(R.string.countdown,getString(R.string.autoshot),left)
  }
  if(lab&&result.quad!=null)android.util.Log.i("BidikPerf","quad=${result.quad.joinToString(",")} preview_px=${preview.width}x${preview.height}")
  if(!pending&&hint==R.string.ready&&!vibrated){
   vibrated=true
   if(prefs.getBoolean("haptic",true))shutter.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
  }
 }
 private fun zoomTo(value:Float){
  auto.cancel()
  val cam=camera?:return
  val limits=cam.cameraInfo.zoomState.value?:return
  zoom=value.coerceIn(limits.minZoomRatio,limits.maxZoomRatio)
  pending=true;shutter.isEnabled=false
  if(req!=null)message(R.string.hold)
  val ticket=++zoomTicket
  val future=cam.cameraControl.setZoomRatio(zoom)
  future.addListener({
   if(ticket==zoomTicket){
    runCatching{future.get()}.onFailure{zoom=limits.zoomRatio;clear(R.string.lost)}
    zoomButton.text=String.format(java.util.Locale.getDefault(),"%.1f×",zoom)
    zoomButton.postDelayed({if(ticket==zoomTicket){pending=false;shutter.isEnabled=!saving&&camera!=null}},150)
   }
  },main)
 }
 private fun gestures(){
  val pinch=ScaleGestureDetector(this,object:ScaleGestureDetector.SimpleOnScaleGestureListener(){
   override fun onScale(d:ScaleGestureDetector):Boolean{
    if(markers.box!=null)resize((d.scaleFactor-1)*size)else zoomTo(zoom*d.scaleFactor)
    return true
   }
  })
  var focus:PointF?=null
  preview.setOnClickListener{
   val tap=focus?:PointF(preview.width/2f,preview.height/2f)
   focus=null
   if(camera!=null)markers.focusAt(tap)
   val point=preview.meteringPointFactory.createPoint(tap.x,tap.y)
   camera?.cameraControl?.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
  }
  val touch=GestureDetector(this,object:GestureDetector.SimpleOnGestureListener(){
   override fun onDown(e:MotionEvent)=true
   override fun onLongPress(e:MotionEvent){if(!pinch.isInProgress)edit(false,e.x/preview.width,e.y/preview.height)}
   override fun onSingleTapUp(e:MotionEvent):Boolean{
    focus=PointF(e.x,e.y)
    return true
   }
  })
  preview.setOnTouchListener{v,e->
   pinch.onTouchEvent(e)
   if(e.pointerCount==1&&markers.box!=null&&e.action==MotionEvent.ACTION_MOVE)move(e.x/v.width,e.y/v.height)
   touch.onTouchEvent(e)
   if(e.action==MotionEvent.ACTION_UP&&focus!=null)v.performClick()
   true
  }
 }
 private fun shoot(){
  val photo=capture?:return
  if(Photos.busy.get()||saving||pending)return
  val token=session
  if(android.animation.ValueAnimator.areAnimatorsEnabled())shutter.animate().scaleX(.88f).scaleY(.88f).setDuration(70).withEndAction{shutter.animate().scaleX(1f).scaleY(1f).setDuration(120).start()}.start()
  clear();saving=true;shutter.isEnabled=false
  Photos.capture(applicationContext,photo){uri->
   runOnUiThread{
    saving=false
    if(!isDestroyed&&::shutter.isInitialized){
     shutter.isEnabled=camera!=null
     toast(if(uri==null)R.string.error else R.string.saved)
     if(uri!=null)retries=0 else if(token==session)unavailable()
    }
   }
  }
 }
 private fun thumbnail(uri:Uri){
  last=uri
  Photos.io.execute{
   val bm=Photos.read(applicationContext,uri,240)
   runOnUiThread{if(!isDestroyed&&last==uri&&bm!=null){thumb.setImageBitmap(bm);thumb.visibility=View.VISIBLE}}
  }
 }
 private fun review(){
  val uri=last?:return
  clear()
  val image=ImageView(this).apply{adjustViewBounds=true;contentDescription=getString(R.string.review)}
  dialog=AlertDialog.Builder(this).setView(image).setPositiveButton(R.string.share){_,_->
   runCatching{startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply{
    type="image/jpeg";putExtra(Intent.EXTRA_STREAM,uri);addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
   },getString(R.string.share)))}.onFailure{toast(R.string.fail)}
  }.setNeutralButton(R.string.export){_,_->exporting=uri;save.launch("Bidik.jpg")}.setNegativeButton(android.R.string.cancel,null).show()
  Photos.io.execute{
   val bm=Photos.read(applicationContext,uri,1600)
   runOnUiThread{if(bm!=null)image.setImageBitmap(bm)else toast(R.string.fail)}
  }
 }
}
