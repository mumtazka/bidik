package dev.bidik.camera

import kotlin.math.*

/** Coordinates are normalized in the upright analysis viewport, not sensor coordinates. */
internal data class ShotBox(val left:Float,val top:Float,val right:Float,val bottom:Float) {
 val width get()=right-left
 val height get()=bottom-top
 val area get()=width*height
 val cx get()=(left+right)*.5f
 val cy get()=(top+bottom)*.5f
 fun array()=floatArrayOf(left,top,right,bottom)
 fun quad()=floatArrayOf(left,top,right,top,right,bottom,left,bottom)
 fun valid()=left.isFinite()&&top.isFinite()&&right.isFinite()&&bottom.isFinite()&&left>=0f&&top>=0f&&right<=1f&&bottom<=1f&&width>0f&&height>0f
 fun intersection(b:ShotBox)=max(0f,min(right,b.right)-max(left,b.left))*max(0f,min(bottom,b.bottom)-max(top,b.top))
 fun contains(b:ShotBox)=intersection(b)>=b.area-1e-6f
 fun iou(b:ShotBox):Float { val i=intersection(b);return i/max(1e-8f,area+b.area-i) }
 companion object{
  val FULL=ShotBox(0f,0f,1f,1f)
  fun from(a:FloatArray?)=if(a?.size==4)ShotBox(a[0],a[1],a[2],a[3]).takeIf{it.valid()}else null
 }
}

/** The selected output uses the same aspect as the viewport. No hidden crop or stretch. */
internal object ShotGeometry {
 fun candidates(subject:ShotBox?=null,ratioNorm:Float=1f,minScale:Float=.4f):List<ShotBox>{
  if(!ratioNorm.isFinite()||ratioNorm !in .05f..20f||!minScale.isFinite()||minScale !in .05f..1f)return emptyList()
  val maxW=min(1f,ratioNorm);val maxH=min(1f,1f/ratioNorm)
  val result=ArrayList<ShotBox>()
  fun add(x:Float,y:Float,w:Float,h:Float){
   val l=x.coerceIn(0f,1f-w);val t=y.coerceIn(0f,1f-h)
   val b=ShotBox(l,t,(l+w).coerceAtMost(1f),(t+h).coerceAtMost(1f))
   if(b.valid()&&(subject==null||b.contains(subject))&&result.none{it.iou(b)>.9999f})result.add(b)
  }
  for(s in (listOf(1f,.95f,.9f,.85f,.8f,.75f,.7f,.65f,.6f,.55f,.5f,.4f,minScale).distinct()).filter{it>=minScale}){
   val w=maxW*s;val h=maxH*s
   for(i in 0..4)for(j in 0..4)add((1-w)*i/4f,(1-h)*j/4f,w,h)
   if(subject!=null)for(i in floatArrayOf(.33f,.5f,.67f))for(j in floatArrayOf(.33f,.5f,.67f))add(subject.cx-w*i,subject.cy-h*j,w,h)
  }
  return result
 }
 fun biggestCentered(ratioNorm:Float=1f):ShotBox{
  val w=min(1f,ratioNorm);val h=min(1f,1f/ratioNorm)
  return ShotBox((1-w)/2,(1-h)/2,(1+w)/2,(1+h)/2)
 }
 fun distinct(scored:List<Pair<ShotBox,Double>>,limit:Int=3):List<ShotBox>{
  val out=ArrayList<ShotBox>()
  for((b,score) in scored.sortedWith(compareByDescending<Pair<ShotBox,Double>>{it.second}.thenByDescending{it.first.area})){
   if(!score.isFinite()||!b.valid())continue
   if(out.none{it.iou(b)>.78f})out.add(b)
   if(out.size==limit)break
  }
  return out
 }
 /** Initial hint corresponds to native tracker direction convention. */
 fun hint(b:ShotBox):Int {
  val dx=b.cx-.5f;val dy=b.cy-.5f
  return if(abs(dx)>.02f||abs(dy)>.02f){
   if(abs(dx)>=abs(dy)){if(dx<0)1 else 2}else if(dy<0)3 else 4
  }else if(b.width<.95f)6 else 0
 }
 fun geometry(b:ShotBox):DoubleArray {
  val w=b.width.toDouble();val h=b.height.toDouble()
  val cx=b.cx.toDouble();val cy=b.cy.toDouble();val dx=abs(cx-.5);val dy=abs(cy-.5)
  return doubleArrayOf(b.left.toDouble(),b.top.toDouble(),b.right.toDouble(),b.bottom.toDouble(),cx,cy,w,h,
    w*h,dx,dy,dx*dx,dy*dy,w*w,h*h,sqrt(w*h),dx*dy)
 }
}
