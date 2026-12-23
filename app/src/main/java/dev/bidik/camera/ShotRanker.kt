package dev.bidik.camera

import kotlin.math.*

/** RGB composition fallback. Not presented as a learned vision model. */
internal object ColorCoach{
 fun recommend(frame:RgbFrame,subject:ShotBox?,ratioNorm:Float=1f,minScale:Float=.4f):List<ShotBox>{
  val center=ShotGeometry.biggestCentered(ratioNorm)
  val w=frame.width;val h=frame.height
  if(w<2||h<2||frame.pixels.size!=w*h)return listOf(center)
  val n=28
  val colors=Array(3){DoubleArray(n*n)}
  for(j in 0 until n)for(i in 0 until n){
   val x0=i*w/n;val x1=max(x0+1,(i+1)*w/n).coerceAtMost(w)
   val y0=j*h/n;val y1=max(y0+1,(j+1)*h/n).coerceAtMost(h)
   var r=0.0;var g=0.0;var b=0.0
   for(y in y0 until y1)for(x in x0 until x1){
    val p=frame.pixels[y*w+x];r+=(p shr 16) and 255;g+=(p shr 8) and 255;b+=p and 255
   }
   val a=((x1-x0)*(y1-y0)*255).coerceAtLeast(1)
   colors[0][j*n+i]=r/a;colors[1][j*n+i]=g/a;colors[2][j*n+i]=b/a
  }
  // Estimate the dominant border color robustly; a global mean wrongly
  // makes uniform background as salient as an isolated foreground subject.
  val border=(0 until n*n).filter{it/n in 0..1||it/n in n-2 until n||it%n in 0..1||it%n in n-2 until n}
  val background=colors.map{c->border.map{c[it]}.sorted().let{it[it.size/2]}}
  val sal=DoubleArray(n*n)
  for(j in 0 until n)for(i in 0 until n){
   val k=j*n+i
   // Color contrast and a local structure cue; not merely grayscale edge energy.
   val contrast=sqrt(colors.indices.sumOf{c->(colors[c][k]-background[c]).pow(2)})
   val chroma=maxOf(colors[0][k],colors[1][k],colors[2][k])-minOf(colors[0][k],colors[1][k],colors[2][k])
   val a=if(i>0)colors.indices.sumOf{c->abs(colors[c][k]-colors[c][k-1])}else 0.0
   val b=if(j>0)colors.indices.sumOf{c->abs(colors[c][k]-colors[c][k-n])}else 0.0
   sal[k]=.78*contrast+.05*chroma+.17*(a+b)/2
  }
  // Remove diffuse background response; preserve broad or patterned scenes
  // by keeping the conservative wide candidate whenever no clear peak exists.
  val floor=sal.sorted()[sal.size/5]
  for(k in sal.indices)sal[k]=max(0.0,sal[k]-floor)
  val total=sal.sum()
  if(total<3.0&&subject==null)return listOf(center)
  val maps=SpatialPool(1,n,sal)
  val boxes=ShotGeometry.candidates(subject,ratioNorm,minScale)
  val scored=boxes.map{b->
   val inside=maps.sum(b)[0]/max(total,.001)
   val margin=ShotBox(b.left+b.width*.06f,b.top+b.height*.06f,b.right-b.width*.06f,b.bottom-b.height*.06f)
   val interior=maps.sum(margin)[0]/max(total,.001)
   // Reward concentration without discarding a contextual scene or overzooming.
   val concentration=inside-b.area
   val rim=max(0.0,inside-interior)
   var s=.60*inside+.45*concentration-.32*rim+.14*sqrt(b.area.toDouble())-.19*abs(b.cx-.5)-.19*abs(b.cy-.5)
   if(subject!=null){
    val occ=subject.area/b.area
    s+=.24*(1-abs(occ-.40f))-.10*(abs((subject.cx-b.cx)/b.width)+abs((subject.cy-b.cy)/b.height))
   }
   b to s
  }
  val sorted=ShotGeometry.distinct(scored)
  val full=scored.minByOrNull{1f-it.first.iou(center)}?.takeIf{it.first.iou(center)>.9999f}
  val best=scored.maxByOrNull{it.second}
  if(full!=null&&best!=null&&best.second-full.second<.025)return listOf(center)+sorted.filter{it.iou(center)<.78f}.take(2)
  val usable=sorted.ifEmpty{if(subject==null||center.contains(subject))listOf(center)else emptyList()}
  // A safe wide alternative remains available; never force an aggressive crop.
  return if(usable.isNotEmpty()&&(subject==null||center.contains(subject))&&usable.none{it.iou(center)>.86f})
   usable.take(2)+center else usable
 }
}

/** Integral map matching the research encoder's NHWC output, 28x28x104 channels. */
internal class SpatialPool(val channels:Int,val size:Int,values:DoubleArray){
 private val stride=(size+1)*channels
 private val integral=DoubleArray((size+1)*stride)
 init {
  require(channels>0&&size>0&&values.size==size*size*channels)
  for(y in 0 until size)for(x in 0 until size)for(c in 0 until channels){
   val i=(y+1)*stride+(x+1)*channels+c
   integral[i]=values[(y*size+x)*channels+c]+integral[i-channels]+integral[i-stride]-integral[i-channels-stride]
  }
 }
 private fun pos(x:Float)=Math.rint(x*size.toDouble()).toInt().coerceIn(0,size)
 private fun bounds(b:ShotBox):IntArray{
  val x=pos(b.left);val y=pos(b.top)
  return intArrayOf(x,y,max(x+1,pos(b.right)).coerceAtMost(size),max(y+1,pos(b.bottom)).coerceAtMost(size))
 }
 fun sum(b:ShotBox):DoubleArray{
  val (x,y,r,t)=bounds(b)
  return DoubleArray(channels){c->integral[t*stride+r*channels+c]-integral[y*stride+r*channels+c]-integral[t*stride+x*channels+c]+integral[y*stride+x*channels+c]}
 }
 private fun cells(b:ShotBox):Int{
  val (x,y,r,t)=bounds(b);return max(1,(r-x)*(t-y))
 }
 fun feature(b:ShotBox):DoubleArray{
  val q=sum(b);val a=cells(b);val full=sum(ShotBox.FULL);val total=size*size
  val inside=DoubleArray(channels){q[it]/a}
  val outside=DoubleArray(channels){(full[it]-q[it])/max(1,total-a)}
  val global=DoubleArray(channels){full[it]/total}
  val parts=listOf(ShotBox(b.left,b.top,b.cx,b.cy),ShotBox(b.cx,b.top,b.right,b.cy),ShotBox(b.left,b.cy,b.cx,b.bottom),ShotBox(b.cx,b.cy,b.right,b.bottom))
  val out=DoubleArray(17+6*channels)
  ShotGeometry.geometry(b).copyInto(out)
  for(c in 0 until channels){out[17+c]=inside[c]-global[c];out[17+channels+c]=outside[c]-global[c]}
  for((i,part) in parts.withIndex()){
   val z=sum(part);val n=cells(part)
   for(c in 0 until channels)out[17+(i+2)*channels+c]=z[c]/n-inside[c]
  }
  return out
 }
}

/** Ridge scaler is folded into coefficients when exported (no model training on phone). */
internal class RgbRankHead(private val weights:DoubleArray,private val bias:Double,
 private val minimumGain:Double=0.0,private val hiddenBias:DoubleArray?=null,private val outputWeights:DoubleArray?=null){
 init{
  val hidden=hiddenBias?.size?:0
  require(bias.isFinite()&&minimumGain.isFinite()&&minimumGain in 0.0..0.5&&weights.all{it.isFinite()})
  if(hidden==0)require(weights.size==641&&outputWeights==null)
  else require(hidden==24&&weights.size==641*hidden&&outputWeights?.size==hidden&&
   hiddenBias!!.all{it.isFinite()}&&outputWeights.all{it.isFinite()})
 }
 fun score(map:SpatialPool,box:ShotBox):Double{
  require(map.channels==104&&map.size==28)
  val f=map.feature(box)
  if(hiddenBias==null||outputWeights==null)return bias+weights.indices.sumOf{weights[it]*f[it]}
  var result=bias
  for(i in hiddenBias.indices){
   var z=hiddenBias[i]
   for(j in f.indices)z+=weights[i*641+j]*f[j]
   result+=max(0.0,z)*outputWeights[i]
  }
  return result
 }
 fun recommend(map:SpatialPool,subject:ShotBox?,ratioNorm:Float=1f,minScale:Float=.4f):List<ShotBox>{
  val all=ShotGeometry.candidates(subject,ratioNorm,minScale).map{it to score(map,it)}
  val recommended=ShotGeometry.distinct(all)
  val center=ShotGeometry.biggestCentered(ratioNorm)
  val reference=all.firstOrNull{it.first.iou(center)>.9999f}
  val best=all.maxByOrNull{it.second}
  if(reference!=null&&best!=null&&best.second-reference.second<minimumGain){
   return (listOf(center)+recommended.filter{it.iou(center)<=.78f}).take(3)
  }
  return if(recommended.isNotEmpty()&&(subject==null||center.contains(subject))&&recommended.none{it.iou(center)>.86f})
   recommended.take(2)+center else recommended
 }
}

/** Research encoder is optional and never silently represented as enabled. */
internal interface SceneEncoder:java.io.Closeable {
 val available:Boolean
 fun recommend(frame:RgbFrame,subject:ShotBox?,minScale:Float=.4f):List<ShotBox>?
}
