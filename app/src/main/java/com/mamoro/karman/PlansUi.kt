package com.mamoro.karman

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun ActionDialog(title:String,onClose:()->Unit,submit:()->Unit,submitLabel:String="Сохранить",
    saving:Boolean=false,error:String?=null,submitEnabled:Boolean=true,content:@Composable ColumnScope.()->Unit) {
    Dialog(onDismissRequest={if(!saving)onClose()},properties=DialogProperties(usePlatformDefaultWidth=false,
        dismissOnBackPress=!saving,dismissOnClickOutside=!saving)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(20.dp)) {
            Surface(Modifier.fillMaxWidth().heightIn(max=maxHeight*.9f),shape=MaterialTheme.shapes.extraLarge,
                color=MaterialTheme.colorScheme.surface) {
                Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
                    Text(title,style=MaterialTheme.typography.titleLarge)
                    CompositionLocalProvider(LocalFormBusy provides saving) {
                        Column(Modifier.fillMaxWidth().weight(1f,fill=false).verticalScroll(rememberScrollState()),
                            verticalArrangement=Arrangement.spacedBy(10.dp),content=content)
                    }
                    error?.let {Text(it,color=MaterialTheme.colorScheme.error)}
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End) {
                        TextButton(enabled=!saving,onClick=onClose){Text("Отмена")}
                        Button(enabled=!saving && submitEnabled,onClick=submit){Text(if(saving)"Сохранение…" else submitLabel)}
                    }
                }
            }
        }
    }
}
@Composable
fun TinySection(title:String,action:String,onAction:()->Unit) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Text(title,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold,modifier=Modifier.weight(1f))
        TextButton(onClick=onAction){Text(action)}
    }
}
@Composable
fun PlansTab(s:Snapshot,vm:KarmanViewModel) {
    var mode by rememberSaveable {mutableStateOf("")}
    var id by rememberSaveable {mutableStateOf<Long?>(null)}
    var name by rememberSaveable {mutableStateOf("")}
    var amount by rememberSaveable {mutableStateOf("")}
    var saved by rememberSaveable {mutableStateOf("0")}
    var accountId by rememberSaveable {mutableLongStateOf(s.accounts.firstOrNull()?.id?:0)}
    var due by rememberSaveable {mutableStateOf(LocalDate.now().plusMonths(1).toString())}
    var expectedDue by rememberSaveable {mutableStateOf<String?>(null)}
    var frequency by rememberSaveable {mutableStateOf("MONTHLY")}
    var auto by rememberSaveable {mutableStateOf(false)}
    var reserve by rememberSaveable {mutableStateOf(true)}
    var deleting by rememberSaveable {mutableStateOf("")}
    var deleteId by rememberSaveable {mutableLongStateOf(0)}
    var deleteName by rememberSaveable {mutableStateOf("")}
    val writer=rememberFormSave(vm)
    LaunchedEffect(mode,deleting){writer.clearError()}
    fun create(type:String){mode=type;id=null;name="";amount="";saved="0";expectedDue=null;auto=false;reserve=true}
    fun remove(type:String,key:Long,title:String){deleting=type;deleteId=key;deleteName=title}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(horizontal=18.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(11.dp)) {
        item {TitleBar("План","Бюджеты, цели, предстоящие платежи")}
        item {KCard{KTitle("Доступно на ближайший месяц");Spacer(Modifier.height(8.dp));MoneyLine(LedgerMath.availableBase(s),"RUB",large=true)
            Text("С учётом всех повторений платежей и резервов",style=MaterialTheme.typography.bodySmall)}}
        item {TinySection("Бюджеты на месяц","+ Лимит"){create("budget")}}
        if(s.budgets.isEmpty())item {EmptyText("Задайте лимит для категории расходов")}
        items(s.budgets,key={"budget:${it.id}"}){b->
            val spent=s.entries.filter{it.kind==Kind.EXPENSE&&it.category==b.category&&YearMonth.from(LocalDate.parse(it.day))==YearMonth.now()}.sumOf{it.baseMinor}
            KCard{
                Row {Text(b.category,Modifier.weight(1f));Text(Money.text(spent,"RUB"))}
                LinearProgressIndicator(progress={(spent.toFloat()/b.monthlyLimitMinor).coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())
                Text("Лимит: ${Money.text(b.monthlyLimitMinor,"RUB")}")
                Row {TextButton(onClick={mode="budget";id=b.id;name=b.category;amount=moneyValue(b.monthlyLimitMinor)}){Text("Изменить")}
                    TextButton(onClick={remove("budget",b.id,b.category)}){Text("Удалить")}}
            }
        }
        item {TinySection("Цели","+ Цель"){create("goal")}}
        if(s.goals.isEmpty())item {EmptyText("Добавьте цель для накоплений")}
        items(s.goals,key={"goal:${it.id}"}){g->KCard{
            Text(g.title,fontWeight=FontWeight.Medium);MoneyLine(g.savedMinor,"RUB")
            LinearProgressIndicator(progress={(g.savedMinor.toFloat()/g.targetMinor).coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())
            Text("Цель: ${Money.text(g.targetMinor,"RUB")}")
            Text(if(g.reserve)"Накопления зарезервированы" else "Без резервирования",style=MaterialTheme.typography.bodySmall)
            Row {TextButton(onClick={mode="goal";id=g.id;name=g.title;amount=moneyValue(g.targetMinor);saved=moneyValue(g.savedMinor);reserve=g.reserve}){Text("Изменить")}
                TextButton(onClick={remove("goal",g.id,g.title)}){Text("Удалить")}}
        }}
        item {TinySection("Предстоящие платежи","+ Платёж"){create("plan")}}
        if(s.plans.isEmpty())item {EmptyText("Подписки и регулярные платежи появятся здесь")}
        items(s.plans,key={"plan:${it.id}"}){p->KCard{
            val a=s.accounts.firstOrNull{it.id==p.accountId}
            Text(p.title,fontWeight=FontWeight.Medium)
            Text("${p.due} · ${when(p.frequency){"MONTHLY"->"Ежемесячно";"WEEKLY"->"Еженедельно";else->"Один раз"}} · ${a?.name.orEmpty()}",style=MaterialTheme.typography.bodySmall)
            MoneyLine(p.amountMinor,a?.currency?:"RUB")
            val paid=p.frequency=="ONCE" && s.entries.any{it.sourceKey=="plan:${p.id}:${p.due}"}
            Text(if(paid)"Оплачено" else if(p.auto)"Автопроведение при открытии" else "Ручное проведение",style=MaterialTheme.typography.bodySmall)
            Row {TextButton(enabled=!writer.busy,onClick={mode="plan";id=p.id;name=p.title;amount=moneyValue(p.amountMinor);accountId=p.accountId;due=p.due;expectedDue=p.due;frequency=p.frequency;auto=p.auto;reserve=p.reserve}){Text("Изменить")}
                TextButton(enabled=!writer.busy,onClick={remove("plan",p.id,p.title)}){Text("Удалить")}}
            if(!paid && LocalDate.parse(p.due)<=LocalDate.now()) OutlinedButton(enabled=!writer.busy,onClick={writer.submit{vm.postPlan(p.id)}}){Text("Отметить оплату")}
        }}
        item {writer.error?.let{Text(it,color=MaterialTheme.colorScheme.error)};Spacer(Modifier.height(80.dp))}
    }
    if(mode.isNotEmpty()) ActionDialog(when(mode){"goal"->if(id==null)"Новая цель" else "Изменить цель";"budget"->"Бюджет категории";else->"Предстоящий платёж"},
        onClose={mode=""},saving=writer.busy,error=writer.error,submit={writer.submit(onSuccess={mode=""}){
            val sum=Money.parse(amount)
            when(mode){
                "budget" -> vm.setBudget(name,sum)
                "goal" -> if(id==null) vm.addGoal(name,sum,reserve) else vm.editGoal(id!!,name,sum,Money.parse(saved),reserve)
                else -> vm.savePlan(id,name,sum,accountId,LocalDate.parse(due),frequency,auto,reserve,expectedDue)
            }
        }}){
        if(mode=="budget" && id!=null)Text(name) else SimpleText(if(mode=="budget")"Категория" else "Название",name,{name=it})
        AmountInput(if(mode=="goal")"Целевая сумма, ₽" else "Сумма",amount,{amount=it})
        if(mode=="goal" && id!=null)AmountInput("Накоплено, ₽",saved,{saved=it})
        if(mode=="plan"){
            Text("Счёт списания");AccountChoices(s.accounts,accountId,{accountId=it})
            SimpleText("Дата (ГГГГ-ММ-ДД)",due,{due=it})
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                listOf("ONCE" to "Разово","WEEKLY" to "Неделя","MONTHLY" to "Месяц").forEach{(key,title)->FilterChip(enabled=!writer.busy,selected=frequency==key,onClick={frequency=key},label={Text(title)})}}
            Row(verticalAlignment=Alignment.CenterVertically){Checkbox(enabled=!writer.busy,checked=auto,onCheckedChange={auto=it});Text("Автоматически проводить при открытии")}
        }
        if(mode!="budget")Row(verticalAlignment=Alignment.CenterVertically){Checkbox(enabled=!writer.busy,checked=reserve,onCheckedChange={reserve=it});Text("Учитывать в резерве")}
    }
    if(deleting.isNotEmpty())ActionDialog("Удалить «$deleteName»?",onClose={deleting=""},submitLabel="Удалить",saving=writer.busy,error=writer.error,
        submit={writer.submit(onSuccess={deleting=""}){when(deleting){"plan"->vm.deletePlan(deleteId);"goal"->vm.deleteGoal(deleteId);else->vm.deleteBudget(deleteId)}}}){
        Text("Ранее внесённые операции и их суммы сохранятся. Будет удалён только выбранный ${if(deleting=="plan")"план платежа" else if(deleting=="goal")"резерв цели" else "лимит"}.")
    }
}
fun moneyValue(minor:Long):String=java.math.BigDecimal.valueOf(minor,2).toPlainString()
