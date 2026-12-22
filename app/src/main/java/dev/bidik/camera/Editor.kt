package dev.bidik.camera
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.core.graphics.scale

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*

private val yellow=Color(0xffffd337)
private val white=Color(0xfff7f7f5)
private val gray=Color(0xffaaaaaa)
private val surface=Color(0xff050505)
private val renderer=Dispatchers.Default.limitedParallelism(1)
private val saving=java.util.concurrent.atomic.AtomicBoolean()

@Composable private fun Action(label:String,active:Boolean=false,enabled:Boolean=true,
                                description:String=label,click:()->Unit){
 Box(Modifier.defaultMinSize(minWidth=48.dp,minHeight=48.dp)
  .semantics{contentDescription=description}
  .clickable(enabled=enabled,role=Role.Button,onClick=click).padding(horizontal=8.dp),
  contentAlignment=Alignment.Center){
  Text(label,color=if(!enabled)Color.DarkGray else if(active)yellow else white,
   fontSize=if(label.length==1)23.sp else 13.sp,maxLines=1,fontWeight=FontWeight.Medium)
 }
}

@Composable
internal fun Editor(source:Uri,onClose:()->Unit){
 val context=LocalContext.current
 val local=LocalConfiguration.current.locales[0].language in listOf("id","in")
 fun t(id:String,en:String)=if(local)id else en
 var location by rememberSaveable(source.toString()){mutableStateOf(source.toString())}
 var busy by remember{mutableStateOf(false)}
 BackHandler{if(!busy)onClose()}
 val picker=rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()){uri->
  if(uri!=null){
   runCatching{context.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)}
   location=uri.toString()
  }
 }
 key(location){
  val uri=remember{location.toUri()}
  val prefs=remember{context.getSharedPreferences("editor-v1",Context.MODE_PRIVATE)}
  var recipe by remember{mutableStateOf(EditRecipe.decode(prefs.getString(location,null)))}
  var tab by rememberSaveable{mutableIntStateOf(0)}
  var tool by rememberSaveable{mutableIntStateOf(1)}
  val undo=remember{mutableStateListOf<EditRecipe>()}
  val redo=remember{mutableStateListOf<EditRecipe>()}
  var original by remember{mutableStateOf<Bitmap?>(null)}
  var preview by remember{mutableStateOf<Bitmap?>(null)}
  var info by remember{mutableStateOf(FrameInfo())}
  var failed by remember{mutableStateOf(false)}
  var compare by remember{mutableStateOf(false)}
  var library by remember{mutableStateOf(false)}
  var menu by remember{mutableStateOf(false)}
  var discard by remember{mutableStateOf(false)}
  var output by remember{mutableStateOf<Uri?>(null)}
  val scope=rememberCoroutineScope()
  fun persist(next:EditRecipe){
   output=null
   recipe=next
   prefs.edit{putString(location,next.encode())}
  }
  fun edit(next:EditRecipe){
   if(next==recipe||busy)return
   if(undo.size==32)undo.removeAt(0)
   undo.add(recipe);redo.clear();persist(next)
  }
  fun share(copy:Uri){
   val send=Intent(Intent.ACTION_SEND).apply{
    type="image/jpeg";putExtra(Intent.EXTRA_STREAM,copy);addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
   }
   runCatching{context.startActivity(Intent.createChooser(send,null))}.onFailure{
    Toast.makeText(context,R.string.fail,Toast.LENGTH_SHORT).show()
   }
  }
  fun export(send:Boolean){
   if(!saving.compareAndSet(false,true))return
   busy=true
   val snapshot=recipe
   scope.launch(start=CoroutineStart.UNDISPATCHED){
    try{
     val copy=withContext(renderer){
      val bitmap=requireNotNull(Photos.read(context.applicationContext,uri,Int.MAX_VALUE))
      val result=EditorRender.render(bitmap,snapshot,info,true)
      try{Photos.saveCopy(context.applicationContext,result)}finally{result.recycle()}
     }
     output=copy
     rememberPhoto(prefs,copy.toString(),true)
     if(send)share(copy)else Toast.makeText(context,R.string.saved,Toast.LENGTH_SHORT).show()
    }catch(cancel:CancellationException){throw cancel}
    catch(_:Exception){Toast.makeText(context,R.string.error,Toast.LENGTH_LONG).show()}
    catch(_:OutOfMemoryError){Toast.makeText(context,R.string.error,Toast.LENGTH_LONG).show()}
    finally{saving.set(false);busy=false}
   }
  }
  LaunchedEffect(uri){
   val bitmap=withContext(Dispatchers.IO){Photos.read(context,uri,1600)}
   original=bitmap;preview=bitmap;failed=bitmap==null
   if(bitmap!=null)rememberPhoto(prefs,location,false)
   info=withContext(Dispatchers.IO){FrameInfo.read(context,uri)}
  }
  val looks=listOf("Natural","Pesisir","Senja","Cetak","Monokrom","Hangat")
  val tabs=if(local)listOf("Tampilan","Sesuaikan","Efek","Bingkai")else listOf("Looks","Adjust","Effects","Frames")
  val frames=if(local)listOf("Tanpa","Putih","Hitam","Kertas","Negatif","Metadata","Tanggal")
             else listOf("None","White","Black","Paper","Negative","Metadata","Date")
  val labels=if(local)listOf("Intensitas","Eksposur","Kontras","Sorotan","Bayangan","Saturasi","Suhu","Rona","Pudar","Vinyet","Butiran","Bocor cahaya")
             else listOf("Amount","Exposure","Contrast","Highlights","Shadows","Saturation","Warmth","Tint","Fade","Vignette","Grain","Light leak")
  val selected=when(tab){0->recipe.look;3->recipe.frame;else->tool}
  val index=if(tab==0)0 else tool
  var sliding by remember(recipe,index){mutableStateOf<Float?>(null)}
  val value=sliding?.toInt()?:recipe.tools[index]
  fun change(n:Int)=recipe.copy(tools=recipe.tools.toMutableList().also{it[index]=n})
  val display=if(sliding!=null)change(value) else recipe
  LaunchedEffect(original,display,info){
   val image=original?:return@LaunchedEffect
   if(display==EditRecipe()){preview=image;return@LaunchedEffect}
   if(sliding!=null)delay(20)
   preview=withContext(renderer){EditorRender.render(image,display,info)}
  }
  val thumbs=remember{mutableStateMapOf<Int,Bitmap>()}
  LaunchedEffect(original,tab,info){
   val image=original?:return@LaunchedEffect
   if(tab!=0&&tab!=3)return@LaunchedEffect
   val thumb=withContext(renderer){
    val scale=192f/maxOf(image.width,image.height)
    image.scale(maxOf(1,(image.width*scale).toInt()),maxOf(1,(image.height*scale).toInt()),true)
   }
   for(i in (if(tab==0)looks else frames).indices){
    val id=tab*10+i
    if(id !in thumbs)thumbs[id]=withContext(renderer){
     EditorRender.render(thumb,if(tab==0)EditRecipe(look=i)else EditRecipe(frame=i),info)
    }
   }
  }
  val enabled=original!=null&&!busy
  val panel:@Composable ()->Unit={
   Column(horizontalAlignment=Alignment.CenterHorizontally){
    val options=when(tab){0->looks.indices;1->1..8;2->9..11;else->frames.indices}
    key(tab){
     Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal=8.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
      for(i in options){
       if(tab==3&&((i==5&&info.details.isBlank())||(i==6&&info.date.isBlank())))continue
       val name=when(tab){0->looks[i];3->frames[i];else->labels[i]}
       val isActive=i==selected
       val shape=RoundedCornerShape(8.dp)
       Column(Modifier.clip(shape).border(if(isActive)2.dp else 1.dp,if(isActive)yellow else Color(0xff343434),shape)
        .semantics{this.selected=isActive}
        .clickable(enabled=enabled,role=Role.Button){
         when(tab){0->edit(recipe.copy(look=i));3->edit(recipe.copy(frame=i));else->tool=i}
        }.padding(horizontal=5.dp,vertical=4.dp).defaultMinSize(minWidth=58.dp,minHeight=40.dp),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
        if(tab==0||tab==3){
         Box(Modifier.size(58.dp,44.dp)){
          thumbs[tab*10+i]?.let{Image(it.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=if(tab==0)ContentScale.Crop else ContentScale.Fit)}
         }
        }
        Text(name,color=if(isActive)yellow else white,fontSize=12.sp,maxLines=1)
       }
      }
     }
    }
    Row(Modifier.fillMaxWidth().height(54.dp).padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically,
     horizontalArrangement=Arrangement.Center){
     if(tab!=3 && (tab!=0||recipe.look!=0)){
      Text(value.toString(),Modifier.width(42.dp),color=white,fontSize=13.sp)
      Slider(sliding?:value.toFloat(),{sliding=it},Modifier.weight(1f).semantics{contentDescription=labels[index]},
       enabled=enabled,valueRange=if(index in 1..7)-100f..100f else 0f..100f,
       onValueChangeFinished={edit(change(sliding?.toInt()?:value));sliding=null},
       colors=SliderDefaults.colors(thumbColor=yellow,activeTrackColor=yellow,inactiveTrackColor=Color.DarkGray))
      Action("↺",enabled=enabled,description=t("Atur ulang","Reset")){edit(change(if(index==0)100 else 0))}
     }else Text(t("Tahan foto untuk melihat asli","Hold photo to compare"),color=gray,fontSize=12.sp)
    }
    BoxWithConstraints(Modifier.fillMaxWidth()){
     Row(Modifier.horizontalScroll(rememberScrollState()).widthIn(min=maxWidth),horizontalArrangement=Arrangement.SpaceEvenly){
      tabs.forEachIndexed{i,label->
       Action(label,tab==i,!busy){
        tab=i;tool=if(i==2)9 else 1
       }
      }
     }
    }
   }
  }
  val photo:@Composable (Modifier)->Unit={mod->
   Box(mod.padding(8.dp).pointerInput(uri){
    detectTapGestures(onPress={compare=true;try{tryAwaitRelease()}finally{compare=false}})
   },contentAlignment=Alignment.Center){
    val current=if(compare)original else preview
    if(current!=null){
     val reveal=remember{Animatable(0f)}
     LaunchedEffect(Unit){reveal.animateTo(1f,tween(240,easing=CubicBezierEasing(.22f,1f,.36f,1f)))}
     Image(current.asImageBitmap(),t("Foto","Photo"),Modifier.fillMaxSize().graphicsLayer{
      alpha=reveal.value;scaleX=.97f+.03f*alpha;scaleY=scaleX
     },contentScale=ContentScale.Fit)
    }else if(failed)Text(t("Foto tidak tersedia","Photo unavailable"),color=white)
    else CircularProgressIndicator(color=yellow)
   }
  }
  Column(Modifier.fillMaxSize().background(surface).safeDrawingPadding()){
   Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
    Action("×",enabled=!busy,description=t("Tutup","Close"),click=onClose)
    Action("↶",enabled=!busy&&undo.isNotEmpty(),description=t("Urungkan","Undo")){
     redo.add(recipe);persist(undo.removeAt(undo.lastIndex))
    }
    Action("↷",enabled=!busy&&redo.isNotEmpty(),description=t("Ulangi","Redo")){
     undo.add(recipe);persist(redo.removeAt(redo.lastIndex))
    }
    Spacer(Modifier.weight(1f))
    if(busy)CircularProgressIndicator(Modifier.size(20.dp),color=yellow,strokeWidth=2.dp)
    else if(output!=null)Action(t("Bagikan","Share"),true){output?.let(::share)}
    else Action(t("Simpan","Save"),true,enabled){export(false)}
    Box{
     Action("⋯",enabled=!busy,description=t("Lainnya","More")){menu=true}
     DropdownMenu(expanded=menu,onDismissRequest={menu=false},containerColor=Color(0xff202020)){
      DropdownMenuItem(text={Text(t("Bagikan salinan","Share copy"),color=white)},enabled=enabled,onClick={
       menu=false;output?.let{share(it)}?:export(true)
      })
      DropdownMenuItem(text={Text(t("Terbaru","Recent"),color=white)},onClick={menu=false;library=true})
      DropdownMenuItem(text={Text(t("Buka foto","Open photo"),color=white)},onClick={
       menu=false;picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
      })
      DropdownMenuItem(text={Text(t("Hapus draf","Discard draft"),color=white)},onClick={menu=false;discard=true})
     }
    }
   }
   BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()){
    if(maxWidth>maxHeight){
     Row(Modifier.fillMaxSize()){
      photo(Modifier.weight(1f).fillMaxHeight())
      Box(Modifier.width(minOf(this@BoxWithConstraints.maxWidth*.52f,370.dp)).align(Alignment.CenterVertically).verticalScroll(rememberScrollState())){panel()}
     }
    }else Column(Modifier.fillMaxSize()){
     photo(Modifier.weight(1f).fillMaxWidth())
     panel()
    }
   }
  }
  if(library)EditorLibrary(prefs,local,{library=false}){entry->
   library=false;location=entry
  }
  if(discard)AlertDialog(onDismissRequest={discard=false},containerColor=Color(0xff202020),
   title={Text(t("Hapus draf?","Discard draft?"),color=white)},
   text={Text(t("Foto asli tetap tersimpan.","Your original photo will remain."),color=gray)},
   confirmButton={Action(t("Hapus","Discard"),true){
    prefs.edit{remove(location)}
    undo.clear();redo.clear();recipe=EditRecipe();discard=false;output=null
   }},
   dismissButton={Action(t("Batal","Cancel")){discard=false}})
 }
}
