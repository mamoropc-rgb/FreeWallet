package com.mamoro.karman
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.YearMonth
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Analytics120Test {
 @get:Rule val compose=createComposeRule()
 private val today=LocalDate.of(2026,12,12)
 private val s=Snapshot(accounts=listOf(Account(1,"Основной","RUB",0,0,1000000)),entries=listOf(
  Entry(1,"2026-12-01",Kind.INCOME,1,3000000,3000000,"Зарплата"),
  Entry(2,"2026-12-05",Kind.EXPENSE,1,650000,650000,"Продукты"),
  Entry(3,"2026-12-10",Kind.EXPENSE,1,280000,280000,"Транспорт"),
  Entry(4,"2026-11-10",Kind.EXPENSE,1,800000,800000,"Продукты"),
  Entry(5,"2026-12-11",Kind.ADJUSTMENT,1,-10000,-10000,"Корректировка баланса")))
 @Test fun categoriesOpenTheirSourceOperationsAndAdjustmentsNeverInflateIncome(){
  var chosen=""
  compose.setContent{KarmanTheme("DARK","FAST"){Column(Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState()).padding(18.dp)){HistoryAnalyticsDashboard(s,YearMonth.of(2026,12),null,today){chosen=it}}}}
  val summary=HistoryAnalytics.calculate(s,YearMonth.of(2026,12),null,today)
  assertEquals(3000000L,summary.incomeMinor);assertEquals(930000L,summary.spentMinor)
  compose.onNodeWithText("На что ушли деньги").performScrollTo().assertIsDisplayed()
  compose.onAllNodesWithText("Продукты",useUnmergedTree=false).onFirst().performScrollTo().performClick()
  assertEquals("Продукты",chosen)
 }
 private fun render(mode:String){
  lateinit var root:android.view.View
  compose.setContent{root=LocalView.current;KarmanTheme(mode,"FAST"){Column(Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState()).padding(18.dp)){HistoryAnalyticsDashboard(s,YearMonth.of(2026,12),null,today)}}}
  val folder=File("build/reports/audit").apply{mkdirs()}
  compose.waitForIdle()
  val bitmap=android.graphics.Bitmap.createBitmap(root.width,root.height,android.graphics.Bitmap.Config.ARGB_8888)
  compose.runOnIdle{root.draw(android.graphics.Canvas(bitmap))}
  File(folder,"analytics-${mode.lowercase()}.png").outputStream().use{assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it))}
  compose.onNodeWithText("Частые записи").performScrollTo()
  val categories=android.graphics.Bitmap.createBitmap(root.width,root.height,android.graphics.Bitmap.Config.ARGB_8888)
  compose.runOnIdle{root.draw(android.graphics.Canvas(categories))}
  File(folder,"analytics-${mode.lowercase()}-categories.png").outputStream().use{assertTrue(categories.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it))}
 }
 @Test fun darkAnalyticsFitsPhoneAndRenders()=render("DARK")
 @Test fun lightAnalyticsFitsPhoneAndRenders()=render("LIGHT")
}
