package dev.bidik.camera
import androidx.core.content.edit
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

import androidx.compose.ui.platform.ComposeView

class MainActivity:ComponentActivity(){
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
 private val main by lazy{ContextCompat.getMainExecutor(this)}
 private val analysis=Executors.newSingleThreadExecutor()
 @Volatile private var encoder:SceneEncoder?=null
 private val landscape get()=resources.configuration.orientation==Configuration.ORIENTATION_LANDSCAPE
 private lateinit var preview:PreviewView
 private lateinit var markers:Overlay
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
 @Volatile private var req:ShotPlan?=null
 @Volatile private var saving=false
 @Volatile private var pending=false
 @Volatile private var slow=false
 private var supported=false
 private val power by lazy{getSystemService(PowerManager::class.java)}
 private val permission=registerForActivityResult(ActivityResultContracts.RequestPermission()){showCamera()}
 private val ui=CameraUi()
 private val cloud=Cloud()
 private var touch:Touch?=null
 private var editing:Uri?=null
 private var zoomTicket=0
 @Volatile private var zoom=1f
 private var running=false
 private var vibrated=false
 private var ramp=false
 private var lastValid=0L
 private val picker=registerForActivityResult(ActivityResultContracts.PickVisualMedia()){it?.let(::editor)}
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  WindowCompat.setDecorFitsSystemWindows(window,false)
  if(lab)analysis.execute{runCatching{assets.open("face.bin").use{Native.faces(it.readBytes())}};encoder=SceneEncoderFactory.create(this)}
  ui.grid=prefs.getBoolean("grid",true)
  savedInstanceState?.getString("editing")?.let{editor(it.toUri())}
  onBackPressedDispatcher.addCallback(this){
   when{
    editing!=null->{editing=null;showCamera()}
    ui.active->clear()
    else->finish()
   }
  }
 }
 override fun onSaveInstanceState(outState:Bundle){
  outState.putString("editing",editing?.toString())
  super.onSaveInstanceState(outState)
 }
 override fun onResume(){
  super.onResume()
  running=true
  retries=0
  sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let{sensors.registerListener(gyro,it,SensorManager.SENSOR_DELAY_GAME)}
  if(editing==null)showCamera()
 }
 override fun onPause(){
  running=false
  sensors.unregisterListener(gyro)
  releaseCamera()
  super.onPause()
 }
 override fun onDestroy(){cloud.close();analysis.execute{encoder?.close();encoder=null};analysis.shutdown();super.onDestroy()}
 private fun releaseCamera(){
  session++
  touch?.dispose()
  clear()
  camera?.cameraInfo?.zoomState?.removeObservers(this)
  detachObservers()
  provider?.unbindAll()
  camera=null;capture=null;supported=false;ui.enabled=false
 }
 private fun editor(uri:Uri){
  releaseCamera()
  editing=uri
  setContentView(ComposeView(this).apply{
   setContent{Editor(uri){editing=null;showCamera()}}
  })
 }
 private fun showCamera(){
  if(!running||editing!=null||isDestroyed||isFinishing)return
  releaseCamera()
  if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){
   val denied=prefs.getBoolean("asked",false)&&!shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)
   setContentView(Button(this).apply{
    text=getString(if(denied)R.string.settings else R.string.allow)
    setTextColor(Color.WHITE);setBackgroundColor(Color.BLACK)
    setOnClickListener{
     if(denied)startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,"package:$packageName".toUri()))
     else{prefs.edit{putBoolean("asked",true)};permission.launch(Manifest.permission.CAMERA)}
    }
   })
   if(!prefs.getBoolean("asked",false)){
    prefs.edit{putBoolean("asked",true)}
    permission.launch(Manifest.permission.CAMERA)
   }
   return
  }
  val token=session
  preview=PreviewView(this).apply{
   implementationMode=PreviewView.ImplementationMode.COMPATIBLE
   scaleType=PreviewView.ScaleType.FILL_CENTER
   contentDescription=getString(R.string.viewfinder)
  }
  if(lab){
   val surface=preview
   var previous=0L
   surface.postOnAnimation(object:Runnable{
    override fun run(){
     if(session!=token)return
     val texture=(surface.getChildAt(0) as? TextureView)?.surfaceTexture
     val stamp=texture?.timestamp?:0L
     if(stamp>0 && stamp!=previous){
      previous=stamp
      android.util.Log.i("BidikPerf","preview_ns=$stamp")
     }
     surface.postOnAnimation(this)
    }
   })
  }
  markers=Overlay(this).also{it.grid=ui.grid}
  val frame=FrameLayout(this).apply{addView(preview);addView(markers)}
  touch=Touch(preview,markers,ui,{camera},{clear()},{arm(it)},::manualZoom)
  preview.setOnTouchListener(touch)
  ViewCompat.addAccessibilityAction(preview,getString(R.string.manual)){_,_->
   if(supported)touch?.begin()
   supported
  }
  fun move(label:Int,x:Float=0f,y:Float=0f,scale:Float=1f){
   ViewCompat.addAccessibilityAction(preview,getString(label)){_,_->touch?.adjust(x,y,scale)==true}
  }
  move(R.string.left,-.05f);move(R.string.right,.05f)
  move(R.string.up,y=-.05f);move(R.string.down,y=.05f)
  move(R.string.grow,scale=1.1f);move(R.string.shrink,scale=.9f)
  ViewCompat.addAccessibilityAction(preview,getString(R.string.track_box)){_,_->
   val box=markers.box
   if(box!=null)arm(box)
   box!=null
  }
  setContentView(ComposeView(this).apply{setContent{CameraChrome(ui,frame,::action,::manualZoom)}})
  prefs.getString("last",null)?.toUri()?.let{uri->
   Photos.io.execute{
    val picture=Photos.read(applicationContext,uri,160)
    runOnUiThread{if(session==token)ui.photo=picture}
   }
  }
  preview.doOnLayout{
   val future=ProcessCameraProvider.getInstance(this)
   future.addListener({if(session==token)runCatching{provider=future.get();bind(token)}.onFailure{unavailable()}},main)
  }
 }
 private fun unavailable(){
  releaseCamera()
  ui.status=R.string.busy
  val token=session
  if(retries++==0)preview.postDelayed({if(session==token)showCamera()},1200)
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
    val pipe=Pipeline(if(landscape)320 else (320*preview.width/preview.height).coerceIn(40,320),if(landscape)(320*preview.height/preview.width).coerceIn(40,320) else 320,lab){encoder}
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
       val result=pipe.process(proxy,request,zoom,pending,slow||constrained,tick<motionUntil)
       if(result?.initial==true)runOnUiThread{if(session==token&&req?.id==result.id)render(result)}
       else if(result!=null && latest.getAndSet(result)==null)runOnUiThread{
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
    slow=prefs.getBoolean("slow",false)
    ui.enabled=!saving
    photo.flashMode=if(cam.cameraInfo.hasFlashUnit())prefs.getInt("flash",ImageCapture.FLASH_MODE_OFF) else ImageCapture.FLASH_MODE_OFF
    observeZoom(cam,token);clear(if(supported)0 else R.string.noanalysis)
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
 private fun observeZoom(cam:androidx.camera.core.Camera,token:Long){
  ui.flash=cam.cameraInfo.hasFlashUnit()
  ui.flashOn=capture?.flashMode==ImageCapture.FLASH_MODE_ON
  cam.cameraInfo.zoomState.observe(this){z->
   if(session==token&&z!=null){
    if(lab)android.util.Log.i("BidikPerf","zoom=${z.zoomRatio} max=${z.maxZoomRatio}")
    zoom=z.zoomRatio;ui.zoom=zoom;ui.low=z.minZoomRatio;ui.high=z.maxZoomRatio
   }
  }
 }
 private fun action(c:Control){
  when(c){
   Control.GRID->{ui.grid=!ui.grid;markers.grid=ui.grid;markers.invalidate();prefs.edit{putBoolean("grid",ui.grid)}}
   Control.DRAW->if(supported)touch?.begin()
   Control.RATIO->{ui.ratio=when(ui.ratio){"3:4"->"1:1";"1:1"->"4:5";"4:5"->"9:16";else->"3:4"};showCamera()}
   Control.SETTINGS->{clear();settings()}
   Control.FLASH->capture?.let{
    ui.flashOn=!ui.flashOn
    it.flashMode=if(ui.flashOn)ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
    prefs.edit{putInt("flash",it.flashMode)}
   }
   Control.RETRY->{retries=0;showCamera()}
   Control.SHUTTER->shoot()
   Control.GALLERY->{
    val uri=prefs.getString("last",null)?.toUri()
    if(uri!=null&&ui.photo!=null)editor(uri)
    else picker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
   }
   Control.SCAN->if(ui.active)clear()else scan()
  }
 }
 private fun settings(){
  val cam=camera?:return
  val options=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(44,24,44,24)}
  val exp=cam.cameraInfo.exposureState
  if(exp.isExposureCompensationSupported){
   options.addView(TextView(this).apply{setText(R.string.exposure)})
   options.addView(SeekBar(this).apply{
    max=exp.exposureCompensationRange.upper-exp.exposureCompensationRange.lower
    progress=exp.exposureCompensationIndex-exp.exposureCompensationRange.lower
    setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
     override fun onStartTrackingTouch(bar:SeekBar){}
     override fun onStopTrackingTouch(bar:SeekBar){}
     override fun onProgressChanged(bar:SeekBar,value:Int,user:Boolean){if(user)cam.cameraControl.setExposureCompensationIndex(value+exp.exposureCompensationRange.lower)}
    })
   })
  }
  options.addView(CheckBox(this).apply{
   setText(R.string.haptic);isChecked=prefs.getBoolean("haptic",true)
   setOnCheckedChangeListener{_,v->prefs.edit{putBoolean("haptic",v)}}
  })
  AlertDialog.Builder(this).setView(options).setPositiveButton(android.R.string.ok,null)
   .setNeutralButton(R.string.online){_,_->cloud.settings(this)}.show()
 }
 private val expire=Runnable{if(req!=null)clear(R.string.lost)}
 private val stale=Runnable{
  if(req!=null){markers.recover();ui.status=R.string.recovering;pauseRamp()}
 }
 private fun pauseRamp(){zoomTicket++;ramp=false;pending=false}
 private fun clear(message:Int=0){
  cloud.cancel();sequence++;req=null;pauseRamp()
  lastValid=0;vibrated=false;ui.active=false;ui.label="";ui.local=false;ui.status=message
  if(::markers.isInitialized){
   markers.removeCallbacks(stale);markers.removeCallbacks(expire)
   markers.box=null;markers.update(null,0)
  }
 }
 private fun scan(){
  if(!supported||saving||pending){ui.status=R.string.noanalysis;return}
  clear()
  val ticket=sequence
  ui.active=true;ui.status=R.string.scanning
  scanStarted=SystemClock.elapsedRealtime()
  if(!cloud.scan(this,preview,zoom,ui.low,ui.high){decision,box,label->
    if(ticket==sequence)when(decision){
     "SELECT"->{arm(box);ui.label=label}
     "KEEP"->clear(R.string.keep)
     "NONE"->clear(R.string.poor)
     else->arm(null)
    }
   })arm(null)
 }
 private fun arm(box:FloatArray?){
  clear()
  if(!supported||saving||pending)return
  if(box!=null&&ui.high>ui.low&&zoomGoal(zoom,box[2]-box[0])>ui.high+.001f){ui.status=R.string.limit;return}
  ui.active=true;ui.local=box==null;ui.status=if(box==null)R.string.scanning else R.string.hold
  req=ShotPlan(sequence,box,zoom,ui.high)
  markers.box=box;markers.invalidate()
  markers.postDelayed(expire,2800)
 }
 private fun render(result:Result){
  val now=SystemClock.elapsedRealtime()
  if(now-result.at>300)return
  if(result.initial&&result.engine!=0)ui.label=getString(result.engine)
  if(result.message in listOf(R.string.poor,R.string.keep,R.string.lost)){
   val local=ui.local
   val label=ui.label
   clear(result.message);ui.local=local;ui.label=label
   return
  }
  markers.removeCallbacks(stale);markers.removeCallbacks(expire)
  markers.postDelayed(stale,260);markers.postDelayed(expire,2000)
  markers.box=null
  if(result.quad==null){
   // Freeze/fade the last known outline during short recovery. It has
   // no directional cue and cannot become Ready or drive auto zoom.
   pauseRamp()
   if(result.recovering){markers.recover();ui.status=R.string.recovering}
   else{markers.update(null,0);ui.status=R.string.lost}
   return
  }
  lastValid=now
  if(scanStarted>0){
   if(lab)android.util.Log.i("BidikPerf","tap_ms=${now-scanStarted}")
   scanStarted=0
  }
  if(ramp&&result.message!=R.string.hold&&result.message!=R.string.zooming)pauseRamp()
  if(result.message==R.string.zooming&&!ramp){
   if(result.goal>ui.high+.001f){clear(R.string.limit);return}
   autoZoom(result.goal)
  }
  ui.status=if(ramp)R.string.zooming else result.message
  markers.update(result.quad,ui.status)
  if(result.message==R.string.ready&&!vibrated){
   vibrated=true
   if(prefs.getBoolean("haptic",true))markers.performHapticFeedback(if(Build.VERSION.SDK_INT>=30)HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)
  }
 }
 private fun manualZoom(value:Float){
  clear()
  val cam=camera?:return
  cam.cameraControl.setZoomRatio(value.coerceIn(ui.low,ui.high))
 }
 private fun autoZoom(goal:Float){
  val cam=camera?:return
  val ticket=++zoomTicket
  val from=zoom
  val begin=SystemClock.elapsedRealtime()
  ramp=true;pending=true
  fun advance(){
   if(ticket!=zoomTicket)return
   val now=SystemClock.elapsedRealtime()
   if(now-lastValid>240){pauseRamp();return}
   val fraction=((now-begin)/730f).coerceAtMost(1f)
   val next=zoomAt(from,goal,fraction).coerceIn(ui.low,ui.high)
   val future=cam.cameraControl.setZoomRatio(next)
   future.addListener({
    if(ticket==zoomTicket){
     if(runCatching{future.get()}.isFailure)clear(R.string.fail)
     else if(fraction>=1f){ramp=false;pending=false}
     else markers.postOnAnimation{advance()}
    }
   },main)
  }
  advance()
 }
 private fun shoot(){
  val photo=capture?:return
  if(saving||Photos.busy.get())return
  clear();saving=true;ui.enabled=false;ui.capturePulse++
  val token=session
  Photos.capture(applicationContext,photo){uri->
   runOnUiThread{
    saving=false
    if(!isDestroyed&&running){
     ui.enabled=camera!=null
     if(uri!=null&&token==session){retries=0;editor(uri)}
     else if(uri==null){Toast.makeText(this,R.string.error,Toast.LENGTH_SHORT).show();if(token==session)unavailable()}
    }
   }
  }
 }
}
