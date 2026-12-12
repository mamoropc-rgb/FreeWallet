package com.mamoro.karman

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.RoundingMode

private fun pricePerCurrency(perBase:Long):String = BigDecimal(1000000)
    .divide(BigDecimal.valueOf(perBase),2,RoundingMode.HALF_UP).toPlainString()
private fun currencyToBaseMicro(price:String):Long {
    val numeric=BigDecimal(price.replace(" ","").replace(',','.'))
    require(numeric>BigDecimal.ZERO && numeric<=BigDecimal(100000))
    return BigDecimal.ONE.divide(numeric,12,RoundingMode.HALF_UP)
        .multiply(BigDecimal(1000000)).setScale(0,RoundingMode.HALF_UP).longValueExact().also{require(it>0)}
}
@Composable
fun SettingsTab(s:Snapshot,vm:KarmanViewModel) {
    val writer=rememberFormSave(vm)
    var editingTemplate by rememberSaveable {mutableStateOf<Long?>(null)}
    var dialog by rememberSaveable {mutableStateOf("")}
    var showTaxonomy by rememberSaveable {mutableStateOf(false)}
    var amount by rememberSaveable {mutableStateOf("")}
    var name by rememberSaveable {mutableStateOf("")}
    var category by rememberSaveable {mutableStateOf("Продукты")}
    var accountId by rememberSaveable(s.accounts) {mutableLongStateOf(s.accounts.firstOrNull()?.id?:0)}
    var kind by rememberSaveable {mutableStateOf(Kind.EXPENSE)}
    var rateCode by rememberSaveable {mutableStateOf("USD")}
    var error by remember {mutableStateOf<String?>(null)}
    var feedback by remember {mutableStateOf("")}
    var importCandidate by remember {mutableStateOf<String?>(null)}
    var deleteTemplateCandidate by remember {mutableStateOf<Template?>(null)}
    var templateTagIds by rememberSaveable {mutableStateOf<List<Long>>(emptyList())}
    var resetStage by remember {mutableIntStateOf(0)}
    var resetPhrase by remember {mutableStateOf("")}
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val exportLauncher=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri:Uri? ->
        if(uri!=null) scope.launch {
            try {
                val data=vm.export()
                withContext(Dispatchers.IO) {context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use{it.write(data)}
                    ?:error("Не удалось создать файл")}
                feedback="Копия сохранена. Не публикуйте её: файл не зашифрован."
            }catch(e:Exception){feedback=e.message?:"Ошибка экспорта"}
        }
    }
    val csvLauncher=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri:Uri? ->
        if(uri!=null) scope.launch {
            try {
                val csv=vm.exportCsv()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(csv) }
                        ?: error("Не удалось записать CSV")
                }
                feedback="История сохранена в CSV. Не публикуйте файл: он содержит финансовые операции."
            } catch(e:Exception) { feedback=e.message?:"Ошибка сохранения CSV" }
        }
    }
    val importLauncher=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri:Uri? ->
        if(uri!=null) scope.launch {
            try {
                val data=withContext(Dispatchers.IO) {context.contentResolver.openInputStream(uri)?.use {input->
                    val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192);var total=0
                    while(true){val n=input.read(buffer);if(n<0)break;total+=n;require(total<=30_000_000){"Файл слишком велик"};out.write(buffer,0,n)}
                    out.toString("UTF-8")
                }
                    ?:error("Не удалось прочитать файл")}
                importCandidate=data;feedback="Копия прочитана. Подтвердите замену данных."
            }catch(e:Exception){feedback=e.message?:"Ошибка импорта"}
        }
    }
    fun start(d:String,value:String="") {writer.clearError();editingTemplate=null;dialog=d;amount=value;error=null}
    BackHandler(enabled=showTaxonomy){if(!writer.busy)showTaxonomy=false}
    if(showTaxonomy) {
        CategoryTagManager(s,vm,onBack={showTaxonomy=false})
        return
    }
    LazyColumn(Modifier.fillMaxSize().testTag("settings-list"),contentPadding=PaddingValues(start=18.dp,end=18.dp,top=8.dp,bottom=30.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item {TitleBar("Ещё","Настройки и данные")}
        item {
            KCard {
                Text("Оформление Premium Glass",fontWeight=FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text("Цветовая тема",style=MaterialTheme.typography.labelLarge)
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                    items(listOf("DARK" to "Тёмная","LIGHT" to "Светлая","SYSTEM" to "Как в системе")) { (key,label) ->
                        FilterChip(selected=s.settings.themeMode==key,
                            onClick={vm.pref("themeMode",key)},label={Text(label)})
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Графика и производительность",style=MaterialTheme.typography.labelLarge)
                listOf(
                    Triple("MAX","Максимальная графика","Анимированные переливы, мягкое свечение и декоративное стекло"),
                    Triple("BALANCED","Сбалансированный","Медленное переливание и один мягкий блик"),
                    Triple("FAST","Максимальная производительность","Статичные градиенты и декоративные формы, без непрерывной анимации")
                ).forEach { (key,title,description) ->
                    Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.fillMaxWidth()) {
                        RadioButton(selected=s.settings.graphicsMode==key,onClick={vm.pref("graphicsMode",key)})
                        Column(Modifier.weight(1f)) {
                            Text(title,style=MaterialTheme.typography.bodyMedium)
                            Text(description,style=MaterialTheme.typography.bodySmall,
                                color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Text("Изменения применяются без перезапуска и сохраняются в резервной копии.",
                    style=MaterialTheme.typography.labelSmall,
                    color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            KCard {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Категории и теги",fontWeight=FontWeight.SemiBold)
                        Text("Создание, переименование, иконки, цвета и удаление",
                            color=MaterialTheme.colorScheme.onSurfaceVariant,
                            style=MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick={showTaxonomy=true}) { Text("Открыть") }
                }
            }
        }
        item {
            KCard {
                Text("База расчёта — российский рубль",fontWeight=FontWeight.SemiBold)
                Spacer(Modifier.height(7.dp))
                Text("Базовые суммы зафиксированы при внесении операций. Курсы нужны только для новых операций и пересчёта отображения.",
                    color=MaterialTheme.colorScheme.onSurfaceVariant)
                listOf("USD","EUR","BYN").forEach { cur ->
                    val perBase=LedgerMath.rateForDisplay(s.settings,cur)
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Text("1 $cur = ${pricePerCurrency(perBase)} ₽",modifier=Modifier.weight(1f))
                        TextButton(onClick={rateCode=cur;start("fx",pricePerCurrency(perBase))}) {Text("Курс")}
                    }
                }
            }
        }

        item {
            KCard {
                Text("Расчёт доступного остатка",fontWeight=FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                val labels=listOf(
                    Triple("extraReserveMinor","Дополнительный резерв",s.settings.extraReserveMinor),
                    Triple("sharedReserveMinor","Общие деньги целей и резервов",s.settings.sharedReserveMinor),
                    Triple("coveredPlansMinor","Платежи, покрытые резервом",s.settings.coveredPlansMinor)
                )
                labels.forEach { (key,title,sum) ->
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(title)
                            Text(Money.text(sum,"RUB"),color=MaterialTheme.colorScheme.onSurfaceVariant,
                                style=MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick={start(key,moneyValue(sum))}) {Text("Изменить")}
                    }
                }
                Text("Перекрытия указываются вручную, чтобы общие деньги и покрытые платежи не вычитались дважды.",
                    style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {TinySection("Быстрые шаблоны","+ Шаблон"){
            name="";amount="";templateTagIds=emptyList();start("template")}}
        if(s.templates.isEmpty()) item {EmptyText("Шаблон с суммой: быстрое проведение. Без суммы: готовая форма.")}
        items(s.templates,key={it.id}) {t ->
            KCard {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(t.title);Text(t.category,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        if(t.tagIds.isNotEmpty()) Text(s.tags.filter {it.id in t.tagIds}.joinToString(" ") {"#${it.name}"},
                            style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    MoneyLine(t.amountMinor,s.accounts.firstOrNull{it.id==t.accountId}?.currency?:"RUB")
                    TextButton(onClick={
                        editingTemplate=t.id;name=t.title;kind=t.kind;category=t.category;accountId=t.accountId;amount=moneyValue(t.amountMinor);templateTagIds=emptyList();templateTagIds=t.tagIds;dialog="template"
                    }) {Text("Изменить")}
                    IconButton(onClick={deleteTemplateCandidate=t}) {
                        Icon(Icons.Default.DeleteOutline,contentDescription="Удалить шаблон",tint=MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        item {
            KCard {
                Text("Резервная копия",fontWeight=FontWeight.SemiBold)
                Text("JSON, локально на устройстве. Импорт заменяет текущие данные; сначала сохраните отдельную копию.",
                    color=MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Button(onClick={exportLauncher.launch("Karman-backup.json")},modifier=Modifier.weight(1f)) {Text("Экспорт")}
                    OutlinedButton(onClick={importLauncher.launch(arrayOf("application/json","text/plain","*/*"))},
                        modifier=Modifier.weight(1f)) {Text("Импорт")}
                }
                if(feedback.isNotEmpty()) Text(feedback,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            KCard {
                Text("Экспорт истории в CSV",fontWeight=FontWeight.SemiBold)
                Text("Операции с датами, счетами, категориями, тегами, валютами и суммами. Подходит для Excel и таблиц.",
                    color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick={
                    csvLauncher.launch("Karman-history-${java.time.LocalDate.now()}.csv")
                }) {Text("Сохранить историю CSV")}
            }
        }
        item {
            KCard {
                Text("Сброс кошелька",fontWeight=FontWeight.SemiBold,
                    color=MaterialTheme.colorScheme.error)
                Text("Безвозвратно удалить все счета, операции, категории, теги, планы и настройки. " +
                    "Останется только пустой счёт «Наличные».",
                    color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick={resetStage=1;resetPhrase=""}) {Text("Сбросить все данные")}
                Text("Перед сбросом сохраните резервную копию JSON. CSV — только для просмотра, а не восстановления.",
                    style=MaterialTheme.typography.labelSmall,
                    color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            KCard {
                Text("Карман · версия ${BuildConfig.VERSION_NAME} · Premium Glass",fontWeight=FontWeight.SemiBold)
                Text("Android 8.0+ · данные хранятся на устройстве · без рекламы и аналитических SDK",
                    color=MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Тёмная и светлая темы. Три режима графики.",
                    color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if(resetStage==1) AlertDialog(
        onDismissRequest={resetStage=0},
        title={Text("Полностью очистить кошелёк?")},
        text={Text("Будут удалены ВСЕ записи, счета и настройки, включая архивные записи старых версий. " +
            "Восстановление возможно только из заранее сохранённого JSON. Продолжить?")},
        confirmButton={TextButton(onClick={resetPhrase="";resetStage=2}) {
            Text("Продолжить",color=MaterialTheme.colorScheme.error)
        }},
        dismissButton={TextButton(onClick={resetStage=0}) {Text("Отмена")}}
    )
    if(resetStage==2) ActionDialog("Подтверждение сброса",onClose={resetStage=0;resetPhrase=""},
        submitLabel="Удалить всё",saving=writer.busy,error=writer.error,submitEnabled=resetPhrase.trim()=="СБРОС",
        submit={writer.submit(onSuccess={resetStage=0;resetPhrase=""}){vm.resetWallet()}}) {
        Text("Введите СБРОС, чтобы окончательно удалить все данные кошелька.")
        SimpleText("Введите СБРОС",resetPhrase,{resetPhrase=it.take(20)})
    }
    if(deleteTemplateCandidate!=null) AlertDialog(
        onDismissRequest={if(!writer.busy)deleteTemplateCandidate=null},
        title={Text("Удалить шаблон?")},
        text={Column{Text("Шаблон «${deleteTemplateCandidate?.title.orEmpty()}» будет удалён. История операций останется без изменений.");writer.error?.let{Text(it,color=MaterialTheme.colorScheme.error)}}},
        confirmButton={TextButton(enabled=!writer.busy,onClick={
            writer.submit(onSuccess={deleteTemplateCandidate=null}){vm.deleteTemplate(requireNotNull(deleteTemplateCandidate).id)}
        }) {Text("Удалить",color=MaterialTheme.colorScheme.error)}},
        dismissButton={TextButton(enabled=!writer.busy,onClick={deleteTemplateCandidate=null}) {Text("Отмена")}})
    if(importCandidate!=null) AlertDialog(onDismissRequest={if(!writer.busy)importCandidate=null},
        title={Text("Восстановить резервную копию?")},
        text={Column{Text("Текущие счета, операции, категории, теги и планы будут заменены. Перед продолжением рекомендуется экспортировать копию текущих данных.");writer.error?.let{Text(it,color=MaterialTheme.colorScheme.error)}}},
        confirmButton={TextButton(enabled=!writer.busy,onClick={writer.submit(onSuccess={importCandidate=null;feedback="Данные восстановлены"}){vm.import(importCandidate.orEmpty())}}) {Text("Заменить данные")}},
        dismissButton={TextButton(enabled=!writer.busy,onClick={importCandidate=null}){Text("Отмена")}})
    if(dialog.isNotBlank()) ActionDialog(title=when(dialog){"fx"->"Курс $rateCode";"template"->if(editingTemplate==null)"Новый шаблон" else "Изменить шаблон";else->"Настройка резерва"},
        onClose={dialog=""},saving=writer.busy,error=writer.error,submit={writer.submit(onSuccess={dialog=""}){
            when(dialog){
                "fx"->vm.pref(when(rateCode){"USD"->"usdPerBaseMicros";"EUR"->"eurPerBaseMicros";else->"bynPerBaseMicros"},currencyToBaseMicro(amount).toString())
                "template"->if(editingTemplate==null)vm.addTemplate(name,kind,category,accountId,if(amount.isBlank())0 else Money.parse(amount),templateTagIds.toList())
                    else vm.editTemplate(editingTemplate!!,name,kind,category,accountId,if(amount.isBlank())0 else Money.parse(amount),templateTagIds.toList())
                else->{val value=Money.parse(amount);require(value>=0);vm.pref(dialog,value.toString())}
            }
        }}) {
        if(dialog=="template") {
            SimpleText("Название",name,{name=it})
            Row(horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                listOf(Kind.EXPENSE to "Расход",Kind.INCOME to "Доход").forEach {(k,l)->
                    FilterChip(selected=kind==k,onClick={kind=k},label={Text(l)})
                }
            }
            SimpleText("Категория",category,{category=it})
            Text("Счёт")
            AccountChoices(s.accounts,accountId,{accountId=it})
            Text("Оставьте сумму пустой — шаблон будет без суммы.")
            AmountInput("Сумма (необязательно)",amount,{amount=it})
            Text("Теги")
            TagChipSelector(s.tags,templateTagIds) {id->
                if(id in templateTagIds) templateTagIds=templateTagIds-id
                else if(templateTagIds.size<12) templateTagIds=templateTagIds+id
            }
        } else {
            if(dialog=="fx") SimpleText("Рублей за 1 $rateCode",amount,{amount=it})
            else AmountInput("Сумма в ₽",amount,{amount=it})
        }
        if(error!=null)Text(error.orEmpty(),color=MaterialTheme.colorScheme.error)
    }
}
