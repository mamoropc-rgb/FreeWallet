package com.mamoro.karman
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.json.JSONObject

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[26])
class BackupTypes120Test {
 @Test fun restoreRejectsCoercedNumbersTextAndGeneratedIdsWithoutChangingTheWallet(){
  val context=ApplicationProvider.getApplicationContext<Context>();context.deleteDatabase("karman_v1.db")
  val db=LedgerDb(context)
  try{
   db.entry(Kind.EXPENSE,db.snapshot().accounts.single().id,12345,"Еда","Заметка")
   val original=db.snapshot();val backup=db.exportJson()
   val mutations=listOf<(JSONObject)->Unit>(
    {it.put("amount_minor","100.9")}, {it.put("amount_minor","100")},
    {it.put("note",123)}, {it.put("id",JSONObject.NULL)}, {it.remove("id")})
   for(change in mutations){
    val root=JSONObject(backup);change(root.getJSONArray("entries").getJSONObject(0))
    assertThrows(Exception::class.java){db.importJson(root.toString())}
    assertEquals(original,db.snapshot());assertEquals(backup,db.exportJson())
   }
  }finally{db.close()}
 }
}
