package com.mamoro.karman

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w400dp-h900dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsFlows120Test {
 @get:Rule val compose=createComposeRule()
 private lateinit var db:LedgerDb
 private lateinit var app:Application
 private lateinit var vm:KarmanViewModel
 private lateinit var activity:ComponentActivity
 @Before fun init(){app=ApplicationProvider.getApplicationContext();app.deleteDatabase("karman_v1.db");db=LedgerDb(app);db.setPreference("graphicsMode","FAST")}
 @After fun close(){db.close()}
 private fun screen(){
  vm=KarmanViewModel(app)
  compose.setContent{activity=LocalContext.current as ComponentActivity;val s by vm.snapshot.collectAsState();KarmanTheme("DARK","FAST"){SettingsTab(s,vm)}}
 }
 private fun scroll(text:String){compose.onNodeWithTag("settings-list").performScrollToNode(hasText(text))}
 private fun deliver(file:File){
  val started=shadowOf(activity).nextStartedActivityForResult
  assertNotNull("SAF picker must be launched",started)
  compose.runOnIdle{activity.activityResultRegistry.dispatchResult(started.requestCode,Activity.RESULT_OK,Intent().setData(Uri.fromFile(file)))}
 }
 @Test fun backupCsvRestoreAndResetUseRealPickerCallbacksAndConfirmation(){
  val account=db.snapshot().accounts.first().id;db.entry(Kind.EXPENSE,account,12345,"Еда")
  screen()
  val backup=File(app.cacheDir,"roundtrip.json");val csv=File(app.cacheDir,"roundtrip.csv")
  backup.delete();csv.delete()
  scroll("Экспорт");compose.onNodeWithText("Экспорт").performClick();deliver(backup)
  compose.waitUntil(15000){backup.exists()&&backup.readText().contains("12345")}
  scroll("Сохранить историю CSV");compose.onNodeWithText("Сохранить историю CSV").performClick();deliver(csv)
  compose.waitUntil(15000){csv.exists()&&csv.readText().contains("Еда")}
  db.entry(Kind.INCOME,account,500,"Проверка")
  scroll("Импорт");compose.onNodeWithText("Импорт").performClick();deliver(backup)
  compose.waitUntil(15000){compose.onAllNodesWithText("Восстановить резервную копию?").fetchSemanticsNodes().isNotEmpty()}
  assertEquals(2,db.snapshot().entries.size)
  compose.onNodeWithText("Заменить данные").performClick()
  compose.waitUntil(15000){db.snapshot().entries.size==1}
  assertEquals(12345L,db.snapshot().entries.single().amountMinor)
  scroll("Сбросить все данные");compose.onNodeWithText("Сбросить все данные").performClick()
  compose.onNodeWithText("Отмена").performClick();assertEquals(1,db.snapshot().entries.size)
  compose.onNodeWithText("Сбросить все данные").performClick();compose.onNodeWithText("Продолжить").performClick()
  compose.onNodeWithText("Удалить всё").assertIsNotEnabled()
  compose.onNodeWithText("Введите СБРОС").performTextInput("СБРОС")
  compose.onNodeWithText("Удалить всё").performClick()
  compose.waitUntil(15000){db.snapshot().entries.isEmpty()}
  assertEquals("Наличные",db.snapshot().accounts.single().name)
 }
 @Test fun completeTemplateEditorPreservesTagsAndDeletionPreservesHistory(){
  val account=db.snapshot().accounts.first().id;val tag=db.saveTag(null,"Дом","#A773FF")
  db.template("Обед",Kind.EXPENSE,"Еда",account,12345,listOf(tag));db.entry(Kind.EXPENSE,account,12345,"Еда")
  screen();scroll("Обед");compose.onAllNodesWithText("Изменить").onLast().performClick()
  compose.onNodeWithText("Название").performTextReplacement("Ужин")
  compose.onNodeWithText("Сумма (необязательно)").performScrollTo().performTextReplacement("250,50")
  compose.onNodeWithText("Сохранить").performClick()
  compose.waitUntil(15000){db.snapshot().templates.single().title=="Ужин"}
  assertEquals(listOf(tag),db.snapshot().templates.single().tagIds)
  assertEquals(25050L,db.snapshot().templates.single().amountMinor)
  compose.onNodeWithContentDescription("Удалить шаблон").performScrollTo().performClick();compose.onNodeWithText("Удалить").performClick()
  compose.waitUntil(15000){db.snapshot().templates.isEmpty()}
  assertEquals(1,db.snapshot().entries.size)
 }
 @Test fun tagsCanBeCreatedRenamedAndDeletedInSettings(){
  screen();scroll("Открыть");compose.onNodeWithText("Открыть").performClick()
  compose.onNodeWithText("Теги").performClick();compose.onNodeWithText("Добавить тег").performClick()
  compose.onNodeWithText("Название тега").performTextInput("Тест")
  compose.onNodeWithText("Сохранить").performClick()
  compose.waitUntil(15000){db.snapshot().tags.size==1}
  compose.onNodeWithContentDescription("Изменить").performClick()
  compose.onNodeWithText("Название тега").performTextReplacement("Важное")
  compose.onNodeWithText("Сохранить").performClick()
  compose.waitUntil(15000){db.snapshot().tags.single().name=="Важное"}
  compose.onNodeWithContentDescription("Удалить").performClick();compose.onNodeWithText("Удалить").performClick()
  compose.waitUntil(15000){db.snapshot().tags.isEmpty()}
 }

}
