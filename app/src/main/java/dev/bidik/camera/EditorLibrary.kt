package dev.bidik.camera
import androidx.core.content.edit
import androidx.core.net.toUri

import android.content.SharedPreferences
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.*
import org.json.JSONArray

// Keep URI references only. History eviction never removes a user's files.
private fun recent(prefs:SharedPreferences):List<String> = runCatching{
 val data=JSONArray(prefs.getString("recent","[]")?:"[]")
 List(data.length()){data.getString(it)}
}.getOrDefault(emptyList())

internal fun rememberPhoto(prefs:SharedPreferences,uri:String,copy:Boolean){
 val items=(listOf(uri)+recent(prefs)).distinct().take(48)
 prefs.edit{
  putString("recent",JSONArray(items).toString())
  if(copy)putBoolean("copy:$uri",true)
 }
}

@Composable
internal fun EditorLibrary(prefs:SharedPreferences,local:Boolean,dismiss:()->Unit,open:(String)->Unit){
 val context=LocalContext.current
 val entries=remember{recent(prefs)}
 Dialog(onDismissRequest=dismiss){
  Column(Modifier.fillMaxWidth().fillMaxHeight(.8f).background(Color(0xff171717),RoundedCornerShape(18.dp)).padding(14.dp)){
   Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
    Text(if(local)"Terbaru" else "Recent",color=Color.White,fontSize=18.sp)
    Spacer(Modifier.weight(1f))
    Box(Modifier.height(48.dp).clickable(onClick=dismiss),contentAlignment=Alignment.Center){
     Text(if(local)"Tutup" else "Close",color=Color(0xffffd337),fontSize=14.sp)
    }
   }
   LazyVerticalGrid(columns=GridCells.Adaptive(100.dp),horizontalArrangement=Arrangement.spacedBy(8.dp),
    verticalArrangement=Arrangement.spacedBy(12.dp)){
    items(entries,key={it}){entry->
     var bitmap by remember{mutableStateOf<Bitmap?>(null)}
     var checked by remember{mutableStateOf(false)}
     LaunchedEffect(entry){
      bitmap=withContext(Dispatchers.IO){Photos.read(context,entry.toUri(),300)}
      checked=true
     }
     val caption=when{
      checked&&bitmap==null->if(local)"Tidak tersedia" else "Unavailable"
      prefs.contains(entry)->if(local)"Draf" else "Draft"
      prefs.getBoolean("copy:$entry",false)->if(local)"Salinan" else "Copy"
      else->if(local)"Asli" else "Original"
     }
     Column(Modifier.clickable(enabled=bitmap!=null){open(entry)}){
      Box(Modifier.fillMaxWidth().aspectRatio(1f).background(Color.Black)){
       bitmap?.let{Image(it.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)}
      }
      Text(caption,color=Color.LightGray,fontSize=12.sp)
     }
    }
   }
  }
 }
}
