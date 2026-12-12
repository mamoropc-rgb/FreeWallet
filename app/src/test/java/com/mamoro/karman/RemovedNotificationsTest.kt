package com.mamoro.karman
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
@RunWith(RobolectricTestRunner::class)
class RemovedNotificationsTest {
 @Test fun oldNotificationPreferencesAndRecordsSurviveWithoutEnablingImport(){
  val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase("karman_v1.db")
  LedgerDb(c).use {db->
   val id=db.snapshot().accounts.first().id
   db.setPreference("bankImportEnabled","1");db.setPreference("bankImportAccountId",id.toString())
   db.writableDatabase.execSQL("INSERT INTO entries(day,kind,from_account,amount_minor,base_minor,category,note,source_key) VALUES('2026-12-01','EXPENSE',$id,1000,1000,'Магнит','','bank:v1:legacy')")
   val text=db.exportJson();db.importJson(text)
   assertFalse(db.snapshot().settings.bankImportEnabled)
   assertEquals(1000L,db.snapshot().entries.single().amountMinor)
   db.editEntryDetails(db.snapshot().entries.single().id,"Еда","История сохранена",java.time.LocalDate.of(2026,12,1))
  }
  val services=c.packageManager.getPackageInfo(c.packageName,android.content.pm.PackageManager.GET_SERVICES).services.orEmpty()
  assertTrue(services.none {it.name.contains("BankNotificationListener")})
 }
}
