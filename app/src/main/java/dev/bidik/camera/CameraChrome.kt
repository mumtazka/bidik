package dev.bidik.camera

import android.graphics.Bitmap
import android.view.View
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import java.util.Locale
import kotlin.math.abs

private val gold=Color(0xffffd337)
private val mint=Color(0xff46d484)
internal class CameraUi {
 var active by mutableStateOf(false)
 var status by mutableIntStateOf(0)
 var local by mutableStateOf(false)
 var enabled by mutableStateOf(false)
 var flash by mutableStateOf(false)
 var flashOn by mutableStateOf(false)
 var grid by mutableStateOf(true)
 var ratio by mutableStateOf("3:4")
 var zoom by mutableFloatStateOf(1f)
 var low by mutableFloatStateOf(1f)
 var high by mutableFloatStateOf(1f)
 var photo by mutableStateOf<Bitmap?>(null)
 var label by mutableStateOf("")
 var capturePulse by mutableIntStateOf(0)
}
internal enum class Control { GRID, SETTINGS, FLASH, RATIO, SCAN, SHUTTER, GALLERY, DRAW, RETRY }
@Composable private fun Glyph(action:Control,description:String,on:Boolean=false,click:()->Unit) {
 val color=if(on)gold else Color.White
 val interaction=remember{MutableInteractionSource()}
 val pressed by interaction.collectIsPressedAsState()
 val scale by animateFloatAsState(if(pressed).88f else 1f,spring(stiffness=700f,dampingRatio=.72f),label="glyph-scale")
 Box(Modifier.size(48.dp).graphicsLayer{scaleX=scale;scaleY=scale}.clip(CircleShape).clickable(interactionSource=interaction,indication=null,onClick=click).semantics{contentDescription=description},contentAlignment=Alignment.Center){
  Canvas(Modifier.size(22.dp)){
   val u=size.width/24
   fun line(a:Int,b:Int,c:Int,d:Int)=drawLine(color,Offset(a*u,b*u),Offset(c*u,d*u),1.6f*u,StrokeCap.Round)
   when(action){
    Control.GRID->{
     drawRect(color,style=Stroke(1.5f*u))
     for(i in listOf(8,16)){line(i,0,i,24);line(0,i,24,i)}
    }
    Control.FLASH->{line(14,1,4,14);line(4,14,11,14);line(11,14,9,23);line(9,23,20,9);line(20,9,13,9);line(13,9,14,1);if(!on)line(2,2,22,22)}
    Control.DRAW->{
     for(x in listOf(2,22))for(y in listOf(3,21)){line(x,y,if(x==2)8 else 16,y);line(x,y,x,if(y==3)9 else 15)}
     drawCircle(color,2*u)
    }
    Control.GALLERY->{drawRect(color,style=Stroke(1.6f*u));drawCircle(color,2*u,Offset(16*u,7*u));line(1,18,8,11);line(8,11,18,22)}
    else->for(i in listOf(4,12,20))drawCircle(color,1.8f*u,Offset(i*u,12*u))
   }
  }
 }
}
@Composable internal fun CameraChrome(ui:CameraUi,frame:View,action:(Control)->Unit,zoom:(Float)->Unit) {
 BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xff050505)).safeDrawingPadding()){
  val wide=maxWidth>maxHeight
  val aspect=ui.ratio.split(":").let{it[0].toFloat()/it[1].toFloat()}
  val ratio=if(wide)1/aspect else aspect
  val side=if(wide)minOf(244.dp,maxWidth*.39f) else 0.dp
  val compact=maxHeight<680.dp
  val band=if(compact)88.dp else 100.dp
  val space=if(wide)maxHeight-12.dp else maxHeight-band-(if(ui.high==ui.low)86.dp else 130.dp)
  val width=minOf((maxWidth-side)*.94f,space*ratio)
  val height=width/ratio
  val start=if(wide)0.dp else 48.dp
  val gap=if(wide)0.dp else (space-height)/2
  Box(Modifier.width(maxWidth-side).fillMaxHeight(),contentAlignment=if(wide)Alignment.Center else Alignment.TopCenter){
   Box(Modifier.padding(top=start+gap).size(width,height).clip(RoundedCornerShape(10.dp))){
    AndroidView(factory={frame},modifier=Modifier.fillMaxSize())
    val flash=remember{Animatable(0f)}
    var seenPulse by remember{mutableIntStateOf(ui.capturePulse)}
    LaunchedEffect(ui.capturePulse){
     val changed=ui.capturePulse!=seenPulse;seenPulse=ui.capturePulse
     if(changed&&android.animation.ValueAnimator.areAnimatorsEnabled()){
      flash.snapTo(.28f);flash.animateTo(0f,tween(130))
     }else flash.snapTo(0f)
    }
    if(flash.value>0f)Box(Modifier.fillMaxSize().background(Color.White.copy(alpha=flash.value)))
   }
  }
  Column(Modifier.align(if(wide)Alignment.CenterEnd else Alignment.TopCenter).width(if(wide)side else maxWidth).fillMaxHeight(),horizontalAlignment=Alignment.CenterHorizontally){
   Row(Modifier.fillMaxWidth(.96f).height(48.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
    Box(Modifier.size(48.dp).clickable{action(Control.RATIO)},contentAlignment=Alignment.Center){Text(if(wide)ui.ratio.split(":").reversed().joinToString(":") else ui.ratio,color=Color.White,fontSize=14.sp,fontWeight=FontWeight.SemiBold)}
    Glyph(Control.GRID,stringResource(R.string.grid),ui.grid){action(Control.GRID)}
    if(!wide||side>=240.dp)Glyph(Control.DRAW,stringResource(R.string.manual)){action(Control.DRAW)}
    if(ui.flash)Glyph(Control.FLASH,stringResource(R.string.flash),ui.flashOn){action(Control.FLASH)}
    Glyph(Control.SETTINGS,stringResource(R.string.settings)){action(Control.SETTINGS)}
   }
   Spacer(Modifier.weight(1f))
   val ready=ui.status==R.string.ready||ui.status==R.string.zooming
   val text=if(ui.status==0)"" else stringResource(ui.status)
   val prefix=ui.label.ifEmpty{if(ui.local)stringResource(R.string.local)else ""}
   Column(Modifier.height(if(wide)86.dp else 38.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
    if(ui.status==R.string.busy)TextButton({action(Control.RETRY)}){Text(stringResource(R.string.retry),color=gold)}
    else Crossfade(if(prefix.isEmpty())text else "$prefix · $text",animationSpec=androidx.compose.animation.core.tween(120),label="guide"){hint->
     Text(hint,color=if(ready)mint else gold,fontSize=13.sp,maxLines=if(wide)2 else 1,overflow=TextOverflow.Ellipsis)
    }
   }
   if(ui.high>ui.low){
    val values=(listOf(ui.low,1f,2f,4f,8f).filter{it in ui.low..ui.high}.distinct().take(5))
    val near=values.minBy{abs(it-ui.zoom)}
    Row(Modifier.height(44.dp).clip(CircleShape).background(Color(0xff191919)).horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically){
     for(n in values){
      val chosen=n==near
      val value=if(chosen)ui.zoom else n
      val bg by animateColorAsState(if(chosen)Color(0xff363636)else Color.Transparent,tween(160),label="zoom-chip")
      Box(Modifier.size(44.dp).clip(CircleShape).background(bg).clickable{zoom(n)},contentAlignment=Alignment.Center){
       Text(String.format(Locale.ROOT,"%.1f",value).removeSuffix(".0")+"×",fontSize=12.sp,color=if(chosen)gold else Color.White)
      }
     }
    }
   }
   Row(Modifier.fillMaxWidth(.9f).height(band),horizontalArrangement=Arrangement.SpaceAround,verticalAlignment=Alignment.CenterVertically){
    val photo=ui.photo
    if(photo==null)Glyph(Control.GALLERY,stringResource(R.string.review)){action(Control.GALLERY)}
    else Image(photo.asImageBitmap(),stringResource(R.string.review),Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).clickable{action(Control.GALLERY)},contentScale=androidx.compose.ui.layout.ContentScale.Crop)
    val shoot=stringResource(R.string.shutter)
    val shutterInteraction=remember{MutableInteractionSource()}
    val pressed by shutterInteraction.collectIsPressedAsState()
    val shutterScale by animateFloatAsState(if(pressed||!ui.enabled).91f else 1f,spring(dampingRatio=.74f,stiffness=650f),label="shutter")
    Box(Modifier.size(72.dp).graphicsLayer{scaleX=shutterScale;scaleY=shutterScale}.clip(CircleShape).border(2.dp,Color.White,CircleShape).clickable(enabled=ui.enabled,interactionSource=shutterInteraction,indication=null){action(Control.SHUTTER)}.semantics{contentDescription=shoot}.padding(5.dp).background(if(ui.enabled)Color.White else Color.Gray,CircleShape))
    val scan=stringResource(if(ui.active)R.string.cancel else R.string.scan)
    val looking=ui.active&&ui.status==R.string.scanning
    val rotation=remember{Animatable(0f)}
    LaunchedEffect(looking){
     rotation.snapTo(0f)
     if(looking&&android.animation.ValueAnimator.areAnimatorsEnabled()){
      while(true){rotation.animateTo(360f,tween(850,easing=LinearEasing));rotation.snapTo(0f)}
     }
    }
    Box(Modifier.size(56.dp).clip(CircleShape).background(if(ui.active)Color(0xff272727) else Color(0xff30270d)).clickable{action(Control.SCAN)}.semantics{contentDescription=scan},contentAlignment=Alignment.Center){
     if(looking)Canvas(Modifier.fillMaxSize().padding(2.dp)){
      drawArc(gold,startAngle=rotation.value-90f,sweepAngle=95f,useCenter=false,style=Stroke(2.5.dp.toPx(),cap=StrokeCap.Round))
     }
     Crossfade(ui.active,animationSpec=androidx.compose.animation.core.tween(140),label="sparkle"){cancel->
      Canvas(Modifier.size(26.dp)){
       val u=size.width/26
       if(cancel){
        drawLine(Color.White,Offset(5*u,5*u),Offset(21*u,21*u),2*u)
        drawLine(Color.White,Offset(21*u,5*u),Offset(5*u,21*u),2*u)
       }else{
        fun star(x:Float,y:Float,r:Float){
         val path=Path()
         for(i in 0..7){
          val angle=i*Math.PI/4
          val rad=if(i%2==0)r else r*.36f
          val px=(x+rad*kotlin.math.cos(angle).toFloat())*u
          val py=(y+rad*kotlin.math.sin(angle).toFloat())*u
          if(i==0)path.moveTo(px,py) else path.lineTo(px,py)
         }
         path.close();drawPath(path,gold)
        }
        star(10f,15f,10f);star(21f,5f,5f)
       }
      }
     }
    }
   }
  }
 }
}
