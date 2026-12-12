package com.mamoro.karman
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import java.time.LocalDate
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[26])
class Transactions120Test {
 private lateinit var db:LedgerDb
 @Before fun init(){val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase("karman_v1.db");db=LedgerDb(c)}
 @After fun close(){db.close()}
 @Test fun correctionsReachTargetAndNeverBecomeIncomeOrSpending(){
  val a=db.snapshot().accounts.first().id
  db.entry(Kind.INCOME,a,10000,"Доход")
  val id=db.correctBalance(a,7000,"Сверка",LocalDate.now(),10000)
  val s=db.snapshot();val correction=s.entries.first{it.id==id}
  assertEquals(-3000L,correction.amountMinor)
  assertEquals(7000L,LedgerMath.cashBase(s))
  assertEquals(0L,LedgerMath.monthSpent(s,java.time.YearMonth.now()))
  assertEquals(10000L,LedgerMath.monthIncome(s,java.time.YearMonth.now()))
  val text=db.exportJson();db.importJson(text)
  assertEquals(s,db.snapshot())
  db.deleteEntry(id);assertEquals(10000L,LedgerMath.cashBase(db.snapshot()))
  db.correctBalance(a,-1000);assertEquals(-1000L,LedgerMath.cashBase(db.snapshot()))
 }
 @Test fun editsKeepIdentityTagsAndHistoricalRateAfterLiveRateChange(){
  db.setPreference("usdPerBaseMicros","10000")
  val a=db.account("USD","USD",10000)
  val tag=db.saveTag(null,"Важное","#123456")
  val id=db.entry(Kind.EXPENSE,a,150,"Еда",tagIds=listOf(tag))
  val old=db.snapshot().entries.single()
  db.setPreference("usdPerBaseMicros","20000")
  db.editEntry(id,300,null,"Еда","Правка",LocalDate.now(),listOf(tag),old)
  val row=db.snapshot().entries.single()
  assertEquals(id,row.id);assertEquals(30000L,row.baseMinor)
  assertEquals(listOf("Важное"),row.tags)
  assertThrows(IllegalArgumentException::class.java){db.editEntry(id,400,null,"Еда","",LocalDate.now(),emptyList(),old)}
 }
 @Test fun transferRejectsHiddenUnequalCreditAndEditsBothAccounts(){
  val a=db.snapshot().accounts.first().id;val b=db.account("Второй","RUB",0)
  assertThrows(IllegalArgumentException::class.java){db.entry(Kind.TRANSFER,a,1000,"Перевод",toId=b,toAmount=5000)}
  val id=db.entry(Kind.TRANSFER,a,1000,"Перевод","Коммент",toId=b)
  db.editEntry(id,2500,9999,"Перевод","Исправлен",LocalDate.now())
  val s=db.snapshot()
  assertEquals(-2500L,LedgerMath.accountLocal(s.accounts.first{it.id==a},s.entries))
  assertEquals(2500L,LedgerMath.accountLocal(s.accounts.first{it.id==b},s.entries))
  assertEquals(0L,LedgerMath.cashBase(s))
  assertEquals("Исправлен",s.entries.single().note)
 }
 @Test fun weeklyReserveUsesAllOccurrences(){
  val day=LocalDate.of(2026,12,12)
  val s=Snapshot(accounts=listOf(Account(1,"Cash","RUB",100000,100000,1000000)),
   plans=listOf(Plan(1,"Weekly",10000,1,"2026-12-13","WEEKLY",false,true,13)))
  assertEquals(50000L,LedgerMath.availableBase(s,day))
 }
 @Test fun versionFourUpgradeDoesNotRewriteHistoricalRows(){
  val c=ApplicationProvider.getApplicationContext<Context>();db.close();c.deleteDatabase("karman_v1.db")
  c.deleteDatabase("karman_v1.db");db=LedgerDb(c)
  val a=db.snapshot().accounts.first().id;db.entry(Kind.EXPENSE,a,1234,"История")
  recreateLegacyDatabase(c,db,4);db=LedgerDb(c)
  val row=db.snapshot().entries.single()
  assertEquals(1234L,row.amountMinor);assertEquals(1234L,row.baseMinor);assertNull(row.rateMicros)
 }
}
