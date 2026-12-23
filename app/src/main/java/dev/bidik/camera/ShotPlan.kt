package dev.bidik.camera

import kotlin.math.*

internal data class ShotPlan(val id:Long, val manual:FloatArray?, val zoomRef:Float, val maxZoom:Float)
internal data class FrameBox(val x:Float,val y:Float,val size:Float) {
    fun fit(minimum:Float):FrameBox {
        val width=size.coerceIn(minimum.coerceIn(.02f,1f),1f)
        val half=width/2
        return FrameBox(x.coerceIn(half,1-half),y.coerceIn(half,1-half),width)
    }
    fun bounds()=floatArrayOf(x-size/2,y-size/2,x+size/2,y+size/2)
    fun resize(right:Float,bottom:Float,minimum:Float):FrameBox {
        val l=x-size/2
        val t=y-size/2
        val width=max(right-l,bottom-t).coerceIn(min(minimum,1-max(l,t)),1-max(l,t))
        return FrameBox(l+width/2,t+width/2,width)
    }
}
internal fun zoomGoal(reference:Float,width:Float)=reference/width
internal fun zoomAt(start:Float,end:Float,fraction:Float):Float {
    val t=fraction.coerceIn(0f,1f)
    return start*exp(ln(end/start)*t*t*(3-2*t))
}
internal fun direction(dx:Float,dy:Float,size:Float,roll:Float=0f):Int {
    val margin=min(.03f,.08f*size)
    return when {
        max(abs(dx),abs(dy))<margin -> if(abs(roll)>2f)5 else 0
        abs(dx)>=abs(dy) -> if(dx<0) 1 else 2
        dy<0 -> 3
        else -> 4
    }
}
internal fun drawnFrame(x0:Float,y0:Float,x:Float,y:Float,minimum:Float):FrameBox {
    val size=max(abs(x-x0),abs(y-y0)).coerceIn(minimum.coerceIn(.02f,1f),1f)
    return FrameBox(x0+if(x<x0)-size/2 else size/2,y0+if(y<y0)-size/2 else size/2,size).fit(minimum)
}

/** A short gap is not a scene cut. Never approve a stale target. */
internal class TrackingRecovery {
 private var first:Long?=null
 private var misses=0
 val active get()=first!=null
 fun miss(now:Long):Boolean {
  val start=first?:now.also{first=it}
  misses++
  return now-start>=850||misses>=18
 }
 fun reset(){first=null;misses=0}
}
