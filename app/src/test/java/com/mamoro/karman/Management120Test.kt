package com.mamoro.karman
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import java.time.LocalDate
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[26])
class Management120Test {
 private lateinit var db:LedgerDb
 @Before fun init(){val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase("karman_v1.db");db=LedgerDb(c)}
 @After fun close(){db.close()}
 @Test fun plansCanBeEditedPausedAndDeletedWithoutChangingPostedExpenses(){
  val a=db.snapshot().accounts.first().id;val today=LocalDate.now()
  val id=db.plan("Счёт",1000,a,today,"MONTHLY",false,true)
  db.postPlan(id,today);val posted=db.snapshot().entries
  val plan=db.snapshot().plans.single()
  db.savePlan(id,"Другой счёт",2000,a,today.plusDays(2),"WEEKLY",true,true,plan.due)
  db.savePlan(id,"Пауза",2000,a,today.plusDays(2),"WEEKLY",false,false,today.plusDays(2).toString())
  db.processAutoPlans(today.plusDays(10));assertEquals(posted,db.snapshot().entries)
  db.deletePlan(id);assertTrue(db.snapshot().plans.isEmpty());assertEquals(posted,db.snapshot().entries)
 }
 @Test fun goalsBudgetsAndTemplatesHaveSafeCompleteManagement(){
  val a=db.snapshot().accounts.first().id
  db.goal("Дом",10000,true);val goal=db.snapshot().goals.single()
  db.editGoal(goal.id,"Отпуск",20000,3000,false);assertEquals("Отпуск",db.snapshot().goals.single().title)
  db.deleteGoal(goal.id);assertTrue(db.snapshot().goals.isEmpty())
  db.budget("Еда",1000);val b=db.snapshot().budgets.single();db.budget("Еда",2000)
  assertEquals(1,db.snapshot().budgets.size);db.deleteBudget(db.snapshot().budgets.single().id)
  val t=db.template("Обед",Kind.EXPENSE,"Еда",a,1000)
  db.entry(Kind.EXPENSE,a,1000,"Еда");val history=db.snapshot().entries
  db.editTemplate(t,"Зарплата",Kind.INCOME,"Доход",a,2000,emptyList())
  db.deleteTemplate(t);assertEquals(history,db.snapshot().entries)
 }
 @Test fun invalidSettingsAndFractionalAmountsRollbackTheEntireRestore(){
  val a=db.snapshot().accounts.first().id;db.entry(Kind.INCOME,a,50000,"Доход")
  val original=db.snapshot();val backup=db.exportJson()
  for((key,value) in listOf("extraReserveMinor" to "-100","usdPerBaseMicros" to "0","themeMode" to "BROKEN")) {
   val root=JSONObject(backup);root.getJSONArray("preferences").put(JSONObject().put("key",key).put("value",value))
   assertThrows(IllegalArgumentException::class.java){db.importJson(root.toString())}
   assertEquals(original,db.snapshot())
  }
  val root=JSONObject(backup);root.getJSONArray("entries").getJSONObject(0).put("amount_minor",100.9)
  assertThrows(IllegalStateException::class.java){db.importJson(root.toString())}
  assertEquals(original,db.snapshot())
 }
 @Test fun oldLongNamesStillRestoreAndCannotBlockAllAutomaticPayments(){
  db.goal("Цель",1000,true)
  val root=JSONObject(db.exportJson());root.getJSONArray("goals").getJSONObject(0).put("title","А".repeat(2001))
  db.importJson(root.toString());db.importJson(db.exportJson())
  assertEquals(2001,db.snapshot().goals.single().title.length)
  val a=db.snapshot().accounts.first().id
  db.writableDatabase.execSQL("INSERT INTO plans(title,amount_minor,account_id,due,frequency,auto,reserve,anchor_day) VALUES(?,1000,?,?, 'ONCE',1,1,1)",arrayOf("Б".repeat(501),a,LocalDate.now().toString()))
  db.processAutoPlans();assertEquals(1,db.snapshot().entries.size)
 }
 @Test fun entryAndTemplateAreAtomicWhenTemplateValidationFails(){
  val a=db.snapshot().accounts.first().id
  assertThrows(IllegalArgumentException::class.java){db.entryWithTemplate(Kind.EXPENSE,a,1000,"Еда","",LocalDate.now(),emptyList(),null,"X".repeat(501),1000)}
  assertTrue(db.snapshot().entries.isEmpty());assertTrue(db.snapshot().templates.isEmpty())
 }
 @Test fun legitimateForeignOpeningBalanceRestoresAboveNativeInputLimit(){
  db.setPreference("usdPerBaseMicros","10000")
  val id=db.account("Резерв","USD",Money.MAX_MINOR)
  val original=db.snapshot();val backup=db.exportJson()
  assertTrue(original.accounts.first{it.id==id}.openingBaseMinor>Money.MAX_MINOR)
  db.importJson(backup);assertEquals(original,db.snapshot())
 }

}
