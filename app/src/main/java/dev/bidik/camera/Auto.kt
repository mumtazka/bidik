package dev.bidik.camera

/** QA only. Every frame must reconfirm readiness. No timer can fire by itself. */
internal class Auto {
 private var first=-1L
 private var previous=-1L
 private var shot=-1L
 private var cooldown=0L
 fun cancel(){first=-1;previous=-1}
 fun tick(now:Long,id:Long,ready:Boolean):Int {
  if(!ready||shot==id||now<cooldown){cancel();return -1}
  if(previous<0||now-previous>200||now<=previous)first=now
  previous=now
  val left=2000-(now-first)
  if(left>0)return ((left+999)/1000).toInt()
  shot=id;cooldown=now+3000;cancel();return 0
 }
}
