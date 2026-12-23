package dev.bidik.camera
import java.io.File
import javax.imageio.ImageIO
import java.awt.image.BufferedImage
import java.awt.RenderingHints
import kotlin.math.*

/** Runs the exact phone RGB fallback on research photos, without Android dependencies. */
fun main(args:Array<String>){
 require(args.size==1)
 for(line in File(args[0]).readLines()){
  val (id,file,ratio)=line.split('\t')
  val src=ImageIO.read(File(file))?:continue
  val scale=min(1.0,320.0/max(src.width,src.height))
  val w=max(1,(src.width*scale).roundToInt());val h=max(1,(src.height*scale).roundToInt())
  val image=BufferedImage(w,h,BufferedImage.TYPE_INT_RGB)
  val g=image.createGraphics()
  g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR)
  g.drawImage(src,0,0,w,h,null);g.dispose()
  val pixels=image.getRGB(0,0,w,h,null,0,w)
  val start=System.nanoTime()
  val b=ColorCoach.recommend(RgbFrame(w,h,pixels),null,ratio.toFloat()).firstOrNull()?:ShotGeometry.biggestCentered(ratio.toFloat())
  println(listOf(id,b.left,b.top,b.right,b.bottom,(System.nanoTime()-start)/1e6).joinToString("\t"))
 }
}
