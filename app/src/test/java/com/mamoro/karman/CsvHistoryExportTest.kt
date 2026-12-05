package com.mamoro.karman

import org.junit.Assert.*
import org.junit.Test

class CsvHistoryExportTest {
    private val source=Account(1,"Т-Банк","RUB",0,0,1_000_000)
    private val target=Account(2,"Наличные","RUB",0,0,1_000_000)

    @Test fun exportContainsMoneyTagsAccountsAndTransfers() {
        val rows=listOf(
            Entry(1,"2026-12-04",Kind.EXPENSE,1,61096,61096,"Пятёрочка","Продукты",tags=listOf("Семья")),
            Entry(2,"2026-12-05",Kind.TRANSFER,1,100000,100000,"Перевод",toAccount=2,toAmountMinor=100000))
        val csv=CsvHistoryExport.render(Snapshot(accounts=listOf(source,target),entries=rows))
        assertTrue(csv.startsWith("\uFEFF"))
        assertTrue(csv.contains("610,96"))
        assertTrue(csv.contains("Пятёрочка"))
        assertTrue(csv.contains("Семья"))
        assertTrue(csv.contains("Наличные"))
        assertEquals(3,csv.lines().count { it.isNotBlank() })
    }
    @Test fun formulaAndQuoteAreEscapedBeforeCsvExport() {
        val entry=Entry(1,"2026-12-05",Kind.EXPENSE,1,100,100,"=SUM(A1:A5)","приказ \"считать\"")
        val csv=CsvHistoryExport.render(Snapshot(accounts=listOf(source),entries=listOf(entry)))
        assertTrue(csv.contains("'=SUM(A1:A5)"))
        assertTrue(csv.contains("приказ \"\"считать\"\""))
    }
    @Test fun emptyHistoryExportsHeaderOnly() {
        assertEquals(1,CsvHistoryExport.render(Snapshot()).lines().count { it.isNotBlank() })
    }
}
