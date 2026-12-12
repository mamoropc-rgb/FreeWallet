package com.mamoro.karman
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w400dp-h900dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UserFlows120Test {
 @get:Rule val compose=createComposeRule()
 private lateinit var db:LedgerDb
 private lateinit var app:Application
 private lateinit var vm:KarmanViewModel
 @Before fun init(){app=ApplicationProvider.getApplicationContext();app.deleteDatabase("karman_v1.db");db=LedgerDb(app);db.setPreference("graphicsMode","FAST")}
 @After fun close(){db.close()}
 private fun screen(content:@Composable (Snapshot,KarmanViewModel)->Unit){
  vm=KarmanViewModel(app)
  compose.setContent{val s by vm.snapshot.collectAsState();KarmanTheme("DARK","FAST"){content(s,vm)}}
 }
 @Test fun transferFormKeepsCommentAndDiscardsHiddenForeignCredit(){
  db.account("Доллары","USD",0);val target=db.account("Рубли","RUB",0)
  screen{_,model->KarmanApp(model)}
  compose.onNodeWithText("Перевод").performScrollTo().performClick()
  compose.onNodeWithText("Сумма").performScrollTo().performTextInput("10")
  compose.onNodeWithText("Зачислится (необязательно)").performScrollTo().performTextInput("50")
  compose.onAllNodesWithText("Рубли · RUB").onLast().performScrollTo().performClick()
  compose.onNodeWithText("Зачислится (необязательно)").assertDoesNotExist()
  compose.onNodeWithText("Дополнительно: дата, заметка, шаблон").performScrollTo().performClick()
  compose.onNodeWithText("Комментарий").performScrollTo().performTextInput("На аренду")
  compose.onNodeWithText("Сохранить").performScrollTo().performClick()
  compose.waitUntil(20000){db.snapshot().entries.isNotEmpty()}
  val e=db.snapshot().entries.single();assertEquals(target,e.toAccount);assertEquals(1000L,e.toAmountMinor);assertEquals("На аренду",e.note)
 }
 @Test fun invalidAccountNameKeepsDialogAndDraft(){
  screen{s,model->AccountsTab(s,model)}
  compose.onNodeWithText("+ Счёт").performScrollTo().performClick()
  compose.onNodeWithText("Банк / группа (например, Т-Банк)").performScrollTo().performTextInput("Черновик банка")
  compose.onNodeWithText("Сохранить").performClick()
  compose.waitUntil(10000){compose.onAllNodes(hasText("Сохранить") and isEnabled()).fetchSemanticsNodes().isNotEmpty()}
  compose.onNodeWithText("Новый счёт").assertExists()
  compose.onNodeWithText("Черновик банка").assertExists()
  assertEquals(1,db.snapshot().accounts.size)
 }
 @Test fun balanceReconciliationCreatesVisibleSeparateEntry(){
  var open by mutableStateOf(true)
  screen{s,model->if(open)BalanceCorrectionDialog(s.accounts.first(),s,model){open=false}}
  compose.onNodeWithText("Фактический баланс (RUB, можно со знаком −)").performScrollTo().performTextReplacement("73")
  compose.onNodeWithText("Сохранить").performClick()
  compose.waitUntil(10000){db.snapshot().entries.isNotEmpty()}
  assertEquals(Kind.ADJUSTMENT,db.snapshot().entries.single().kind)
  assertEquals(7300L,LedgerMath.cashBase(db.snapshot()))
 }
 @Test fun historyAmountCanBeChangedWithoutReplacingTheEntry(){
  val a=db.snapshot().accounts.first().id;val id=db.entry(Kind.EXPENSE,a,10000,"Еда")
  screen{s,model->HistoryTab(s,model,java.time.LocalDate.now()) {}}
  compose.onNodeWithText("Еда").performScrollTo().performClick()
  compose.onNodeWithText("Изменить").performClick()
  compose.onNodeWithText("Сумма операции").performScrollTo().performTextReplacement("250")
  compose.onNodeWithText("Сохранить").performClick()
  compose.waitUntil(10000){db.snapshot().entries.single().amountMinor==25000L}
  assertEquals(id,db.snapshot().entries.single().id)
 }
 @Test fun upcomingPlanCanBeCreatedEditedAndDeletedThroughUi(){
  screen{s,model->PlansTab(s,model)}
  compose.onNodeWithText("+ Платёж").performScrollTo().performClick()
  compose.onNodeWithText("Название").performTextInput("Аренда")
  compose.onNodeWithText("Сумма").performTextInput("100")
  compose.onNodeWithText("Сохранить").performClick()
  compose.waitUntil(10000){db.snapshot().plans.size==1}
  compose.onNodeWithText("Изменить").performScrollTo().performClick()
  compose.onNodeWithText("Сумма").performTextReplacement("200")
  compose.onNodeWithText("Сохранить").performClick()
  compose.waitUntil(10000){db.snapshot().plans.single().amountMinor==20000L}
  compose.onNodeWithText("Удалить").performScrollTo().performClick()
  compose.onAllNodesWithText("Удалить").onLast().performClick()
  compose.waitUntil(10000){db.snapshot().plans.isEmpty()}
  assertTrue(db.snapshot().entries.isEmpty())
 }
 @Test fun goalsAndBudgetsCanBeEditedAndRemovedWithoutChangingCash(){
  db.goal("Отпуск",100000,true);db.budget("Продукты",50000)
  val history=db.snapshot().entries
  screen{s,model->PlansTab(s,model)}
  compose.onAllNodesWithText("Изменить").onFirst().performScrollTo().performClick()
  compose.onNodeWithText("Сумма").performTextReplacement("750")
  compose.onNodeWithText("Сохранить").performClick()
  compose.waitUntil(10000){db.snapshot().budgets.single().monthlyLimitMinor==75000L}
  compose.onAllNodesWithText("Удалить").onFirst().performScrollTo().performClick()
  compose.onAllNodesWithText("Удалить").onLast().performClick()
  compose.waitUntil(10000){db.snapshot().budgets.isEmpty()}
  compose.onNodeWithText("Изменить").performScrollTo().performClick()
  compose.onNodeWithText("Название").performTextReplacement("Дом")
  compose.onNodeWithText("Накоплено, ₽").performScrollTo().performTextReplacement("350")
  compose.onNodeWithText("Сохранить").performClick()
  compose.waitUntil(10000){db.snapshot().goals.single().savedMinor==35000L}
  assertEquals("Дом",db.snapshot().goals.single().title)
  compose.onNodeWithText("Удалить").performScrollTo().performClick()
  compose.onAllNodesWithText("Удалить").onLast().performClick()
  compose.waitUntil(10000){db.snapshot().goals.isEmpty()}
  assertEquals(history,db.snapshot().entries)
 }

 @Test fun historyCanReachAnOperationOlderThanTwelveMonths(){
  val today=java.time.LocalDate.now();val old=today.minusYears(3)
  db.entry(Kind.EXPENSE,db.snapshot().accounts.first().id,100,"Старая запись",date=old)
  screen{s,model->HistoryTab(s,model,today){}}
  val format=java.time.format.DateTimeFormatter.ofPattern("LLLL yyyy",java.util.Locale.forLanguageTag("ru-RU"))
  compose.onNodeWithText(today.format(format)).performClick()
  compose.onNodeWithText(old.format(format)).performScrollTo().performClick()
  compose.onNodeWithText("Старая запись").performScrollTo().assertIsDisplayed()
 }

}
