package com.mamoro.karman

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26])
class TemplateTagsTest {
    private lateinit var db: LedgerDb
    private lateinit var context: Context
    @Before fun prepare() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase("karman_v1.db")
        db = LedgerDb(context)
    }
    @After fun finish() = db.close()
    private fun account() = db.snapshot().accounts.first().id
    private fun tags() = listOf(db.saveTag(null, "Работа", "#48DBAB"), db.saveTag(null, "Поездка", "#A773FF"))

    @Test fun savedTemplateTagsSurviveReopenAndAreUsedByFixedAmountEntries() {
        val tags = tags()
        val id = db.template("Обед", Kind.EXPENSE, "Кафе", account(), 45000, tags + tags.first())
        db.close(); db = LedgerDb(context)
        val template = db.snapshot().templates.single()
        assertEquals(id, template.id)
        assertEquals(tags.toSet(), template.tagIds.toSet())
        repeat(2) {
            db.entry(template.kind, template.accountId, template.amountMinor, template.category, tagIds = template.tagIds)
        }
        assertEquals(2, db.snapshot().entries.size)
        assertTrue(db.snapshot().entries.all { it.tags.toSet() == setOf("Работа", "Поездка") })
        assertEquals(-90000L, LedgerMath.totalBase(db.snapshot()))
    }

    @Test fun tagsChangedWhileUsingAnAmountlessTemplateAreRememberedForNextTime() {
        val tags = tags()
        val id = db.template("Обед", Kind.EXPENSE, "Кафе", account(), 0)
        db.entry(Kind.EXPENSE, account(), 30000, "Кафе", tagIds = tags, templateId = id)
        db.close(); db = LedgerDb(context)
        val next = db.snapshot().templates.single()
        assertEquals(tags.toSet(), next.tagIds.toSet())
        db.entry(next.kind, next.accountId, 50000, next.category, tagIds = next.tagIds, templateId = id)
        assertTrue(db.snapshot().entries.all { it.tags.size == 2 })
        db.entry(next.kind, next.accountId, 10000, next.category, tagIds = emptyList(), templateId = id)
        assertTrue(db.snapshot().templates.single().tagIds.isEmpty())
        assertTrue(db.snapshot().entries.first().tags.isEmpty())
        assertEquals(2, db.snapshot().entries.last().tags.size)
    }

    @Test fun templateTagsRoundTripThroughJsonAndOldBackupsRemainReadable() {
        val tags = tags()
        val id = db.template("Шаблон", Kind.INCOME, "Зарплата", account(), 0, tags)
        val backup = db.exportJson()
        db.resetWallet()
        db.importJson(backup)
        assertEquals(tags.toSet(), db.snapshot().templates.single().tagIds.toSet())
        assertEquals(id, db.snapshot().templates.single().id)
        val old = JSONObject(backup).apply { remove("template_tags") }
        db.importJson(old.toString())
        assertTrue(db.snapshot().templates.single().tagIds.isEmpty())
        assertEquals(2, db.snapshot().tags.size)
    }

    @Test fun deletingOrRenamingATagKeepsTemplatesAndExistingMoneyIntact() {
        val tags = tags()
        val id = db.template("Обед", Kind.EXPENSE, "Кафе", account(), 10000, tags)
        db.entry(Kind.EXPENSE, account(), 10000, "Кафе", tagIds = tags)
        db.saveTag(tags.first(), "Служба", "#48DBAB")
        assertEquals(tags.toSet(), db.snapshot().templates.single().tagIds.toSet())
        assertTrue("Служба" in db.snapshot().entries.single().tags)
        db.deleteTag(tags.first())
        assertEquals(listOf(tags.last()), db.snapshot().templates.single().tagIds)
        assertEquals(listOf("Поездка"), db.snapshot().entries.single().tags)
        db.setTemplateTags(id, emptyList())
        assertTrue(db.snapshot().templates.single().tagIds.isEmpty())
        assertEquals(-10000L, LedgerMath.totalBase(db.snapshot()))
        db.deleteTemplate(id)
        db.readableDatabase.rawQuery("SELECT count(*) FROM template_tags", null).use {
            assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0))
        }
        assertEquals(1, db.snapshot().entries.size)
    }

    @Test fun invalidTemplateTagsRollBackEntryAndKeepPreviousTemplateTags() {
        val tag = tags().first()
        val id = db.template("Обед", Kind.EXPENSE, "Кафе", account(), 0, listOf(tag))
        assertThrows(IllegalArgumentException::class.java) {
            db.entry(Kind.EXPENSE, account(), 10000, "Кафе", tagIds = listOf(tag), templateId = id + 100)
        }
        assertThrows(IllegalArgumentException::class.java) { db.setTemplateTags(id, listOf(tag + 9999)) }
        assertTrue(db.snapshot().entries.isEmpty())
        assertEquals(listOf(tag), db.snapshot().templates.single().tagIds)
        val invalid = JSONObject(db.exportJson()).apply {
            getJSONArray("template_tags").getJSONObject(0).put("tag_id", tag + 9999)
        }
        assertThrows(Exception::class.java) { db.importJson(invalid.toString()) }
        assertEquals(listOf(tag), db.snapshot().templates.single().tagIds)
    }

    @Test fun versionThreeUpgradePreservesBalancesHistoryTagsAndOldTemplates() {
        val tag = tags().first()
        val id = db.template("Раньше", Kind.EXPENSE, "Кафе", account(), 0)
        db.entry(Kind.INCOME, account(), 90000, "Зарплата", tagIds = listOf(tag))
        db.setPreference("themeMode", "LIGHT")
        db.writableDatabase.execSQL("DROP TABLE template_tags")
        db.writableDatabase.version = 3
        db.close(); db = LedgerDb(context)
        val state = db.snapshot()
        assertEquals(4, db.readableDatabase.version)
        assertEquals(90000L, LedgerMath.totalBase(state))
        assertEquals(listOf("Работа"), state.entries.single().tags)
        assertEquals(id, state.templates.single().id)
        assertTrue(state.templates.single().tagIds.isEmpty())
        assertEquals("LIGHT", state.settings.themeMode)
        db.setTemplateTags(id, listOf(tag))
        db.resetWallet()
        assertTrue(db.snapshot().templates.isEmpty())
        assertTrue(db.snapshot().tags.isEmpty())
        assertEquals(0L, LedgerMath.totalBase(db.snapshot()))
    }
}
