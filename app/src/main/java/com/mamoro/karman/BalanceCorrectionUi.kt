package com.mamoro.karman
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.*
import java.time.LocalDate

@Composable
fun BalanceCorrectionDialog(a:Account,s:Snapshot,vm:KarmanViewModel,onClose:()->Unit) {
    val writer=rememberFormSave(vm)
    val current=LedgerMath.accountLocal(a,s.entries)
    val expected=rememberSaveable(a.id){current}
    var target by rememberSaveable(a.id){mutableStateOf(moneyValue(current))}
    var note by rememberSaveable(a.id){mutableStateOf("")}
    var day by rememberSaveable(a.id){mutableStateOf(LocalDate.now().toString())}
    ActionDialog("Скорректировать баланс",onClose,submit={writer.submit(onSuccess=onClose){
        vm.correctBalance(a.id,Money.parse(target),note,LocalDate.parse(day),expected)
    }},saving=writer.busy,error=writer.error) {
        Text(a.name,style=MaterialTheme.typography.titleMedium)
        Text("Сейчас: ${Money.text(current,a.currency)}")
        SimpleText("Фактический баланс (${a.currency}, можно со знаком −)",target,{target=it})
        runCatching {Math.subtractExact(Money.parse(target),current)}.getOrNull()?.let {delta->Text("Изменение: ${Money.text(delta,a.currency)}")}
        SimpleText("Комментарий",note,{note=it})
        SimpleText("Дата (ГГГГ-ММ-ДД)",day,{day=it})
        Text("Разница сохранится в истории как «Корректировка баланса». Она не попадёт в доходы и расходы.",style=MaterialTheme.typography.bodySmall)
    }
}
