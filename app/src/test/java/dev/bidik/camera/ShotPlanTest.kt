package dev.bidik.camera

import org.junit.Assert.*
import org.junit.Test

class ShotPlanTest {
 @Test fun absoluteZoomAndOrientation(){
  assertEquals(1.7f,zoomGoal(.5f,.2941176f),.0001f)
  assertEquals(5f,zoomGoal(.5f,.1f),.0001f)
  val path=(0..100).map{zoomAt(.5f,5f,it/100f)}
  assertTrue(path.zipWithNext().all{it.first<=it.second})
  assertEquals(5f,path.last(),.0001f)
  assertEquals(1,direction(-.37f,.08f,.1f))
  assertEquals(2,direction(.02f,.001f,.1f))
  assertEquals(3,direction(0f,-.02f,.1f))
  assertEquals(4,direction(0f,.02f,.1f))
  assertEquals(0,direction(0f,.007f,.1f))
 }
 @Test fun handlePreservesAnchorAndBounds(){
  val box=FrameBox(.35f,.55f,.3f)
  for(i in -100..150){
   val b=box.resize(i/100f,i/110f,.1f).bounds()
   assertEquals(.2f,b[0],.0001f)
   assertEquals(.4f,b[1],.0001f)
   assertEquals(b[2]-b[0],b[3]-b[1],.0001f)
   assertTrue(b.all{it in 0f..1.000001f})
  }
 }
 @Test fun rollPreventsFalseAlignment(){
  for(roll in listOf(-15f,-2.1f,2.1f,15f)){
   assertEquals(5,direction(0f,0f,.5f,roll))
   assertEquals(2,direction(.15f,0f,.5f,roll))
  }
  assertEquals(0,direction(.001f,.002f,.5f,1.9f))
 }
 @Test fun drawToOutput(){
  for(dx in listOf(-.3f,.3f))for(dy in listOf(-.3f,.3f)){
   val box=drawnFrame(.5f,.5f,.5f+dx,.5f+dy,.1f)
   assertEquals(.5f+dx/2,box.x,.00001f)
   assertEquals(.5f+dy/2,box.y,.00001f)
   val b=box.bounds()
   for((w,h) in listOf(1080 to 1920,320 to 240,4000 to 3000)){
    val zoom=zoomGoal(1f,box.size)
    for(i in 0..3){
     val center=if(i%2==0)box.x else box.y
     val n=if(i%2==0)w else h
     val pixel=((b[i]-center)*zoom+.5f)*n
     assertEquals(if(i<2)0f else n.toFloat(),pixel,.01f)
     assertEquals(b[i]*n,(pixel/n/zoom-.5f/zoom+center)*n,.01f)
    }
   }
  }
 }
}
