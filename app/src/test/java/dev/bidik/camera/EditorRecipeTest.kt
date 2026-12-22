package dev.bidik.camera

import org.junit.Assert.assertEquals
import org.junit.Test

class EditorRecipeTest {
 @Test fun allPresetsAndFrameStatesRoundTrip(){
  for(look in 0..5)for(frame in 0..6){
   val recipe=EditRecipe(look,frame,listOf(63,-100,-40,12,87,8,-4,37,0,37,13,6))
   assertEquals(recipe,EditRecipe.decode(recipe.encode()))
  }
 }
 @Test fun unreadableDraftRestoresOriginal(){
  val text=EditRecipe(look=1).encode()
  for(invalid in listOf(null,"","1,1,1",text.replaceFirst("1","2"),text.replace("100","101"),
   text.replace("100","-1"),text+",0",EditRecipe(look=6).encode(),EditRecipe(frame=-1).encode())){
   assertEquals(EditRecipe(),EditRecipe.decode(invalid))
  }
 }
}
