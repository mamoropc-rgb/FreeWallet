package com.mamoro.karman
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[26])
class AllMigrations120Test {
 @Test fun eachInstalledSchemaKeepsAccountsHistoryPlansGoalsAndTemplates(){
  val context=ApplicationProvider.getApplicationContext<Context>()
  for(version in 1..4){
   context.deleteDatabase("karman_v1.db")
   var db=LedgerDb(context)
   val a=db.snapshot().accounts.single().id
   db.entry(Kind.EXPENSE,a,15025,"Еда","История")
   db.plan("Аренда",10000,a,LocalDate.of(2027,1,31),"MONTHLY",true,true)
   db.goal("Дом",500000,true);db.budget("Еда",90000)
   db.template("Обед",Kind.EXPENSE,"Еда",a,15025)
   val before=db.snapshot()
   recreateLegacyDatabase(context,db,version);db=LedgerDb(context)
   try{
    val after=db.snapshot()
    assertEquals("schema $version accounts",before.accounts,after.accounts)
    assertEquals(before.entries.map{it.copy(rateMicros=null)},after.entries)
    assertEquals(before.goals,after.goals);assertEquals(before.plans,after.plans)
    assertEquals(before.budgets,after.budgets);assertEquals(before.templates,after.templates)
    assertEquals(LedgerMath.cashBase(before),LedgerMath.cashBase(after))
    db.importJson(db.exportJson());assertEquals(after,db.snapshot())
   }finally{db.close()}
  }
 }
}
