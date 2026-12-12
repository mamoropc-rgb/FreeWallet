package com.mamoro.karman

import java.math.BigDecimal

/** Human-readable report only: NOT an import/backup format. No network or SDK is involved. */
object CsvHistoryExport {
    private fun money(minor: Long): String = BigDecimal.valueOf(minor, 2)
        .toPlainString().replace('.', ',')

    /** Escape CSV and neutralize spreadsheet formulas inside user-controlled text fields. */
    private fun cell(value: String): String {
        val clean=value.replace('\r',' ').replace('\n',' ').replace('\t',' ')
        val trimmed=clean.trimStart()
        val escaped = if(trimmed.isNotEmpty() && trimmed[0] in "=+-@") "'$clean" else clean
        return "\"${escaped.replace("\"", "\"\"")}\""
    }

    fun render(snapshot: Snapshot): String {
        val accounts = snapshot.accounts.associateBy { it.id }
        val rows=sequence {
            yield(listOf("Дата","Тип","Счёт","Счёт получателя","Категория","Комментарий",
                "Теги","Сумма","Валюта","Получено при переводе","Валюта получателя","Сумма в RUB"))
            for(e in snapshot.entries.sortedWith(compareBy<Entry>{it.day}.thenBy{it.id})) {
                val source=accounts[e.fromAccount]
                val destination=e.toAccount?.let(accounts::get)
                val type=when(e.kind) {
                    Kind.ADJUSTMENT -> "Корректировка баланса"
                    Kind.EXPENSE -> "Расход"
                    Kind.INCOME -> "Доход"
                    Kind.TRANSFER -> "Перевод"
                    Kind.BUY -> "Архив: покупка бумаги"
                    Kind.SELL -> "Архив: продажа бумаги"
                    Kind.COUPON -> "Архив: купон"
                    else -> "Другая операция"
                }
                yield(listOf(e.day,type,source?.name.orEmpty(),destination?.name.orEmpty(),
                    e.category,e.note,e.tags.joinToString(", "),money(e.amountMinor),
                    source?.currency.orEmpty(),
                    if(e.kind==Kind.TRANSFER) e.toAmountMinor?.let(::money).orEmpty() else "",
                    destination?.currency.orEmpty(),money(e.baseMinor)))
            }
        }
        return "\uFEFF" + rows.joinToString("\r\n") { row -> row.joinToString(";") { cell(it) } } + "\r\n"
    }
}
