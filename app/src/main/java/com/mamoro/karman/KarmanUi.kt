package com.mamoro.karman

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import java.time.LocalDate
import java.time.YearMonth

private val Accent=Color(0xFF8C4DFF)
private val Green=Color(0xFF48DBAB)
val LocalPremiumGraphics = androidx.compose.runtime.compositionLocalOf { "BALANCED" }

@Composable
fun KarmanTheme(mode:String, graphicsMode:String, content: @Composable () -> Unit) {
    val systemDark=androidx.compose.foundation.isSystemInDarkTheme()
    val dark=when(mode) { "LIGHT"->false; "SYSTEM"->systemDark; else->true }
    val scheme=if(dark) darkColorScheme(
        primary=Color(0xFFA773FF),onPrimary=Color(0xFF0A0C1A),
        background=Color(0xFF080C1C),onBackground=Color(0xFFF7F5FF),
        surface=Color(0xFF171B34),onSurface=Color(0xFFF7F5FF),
        surfaceVariant=Color(0xFF292949),onSurfaceVariant=Color(0xFFC7C1E2),
        error=Color(0xFFFF858E),outline=Color(0xFF544877)
    ) else lightColorScheme(
        primary=Color(0xFF7737DE),onPrimary=Color.White,
        background=Color(0xFFF0EEFF),onBackground=Color(0xFF15132C),
        surface=Color(0xFFFCFAFF),onSurface=Color(0xFF15132C),
        surfaceVariant=Color(0xFFE7E2FB),onSurfaceVariant=Color(0xFF554F70),
        error=Color(0xFFC63249),outline=Color(0xFFCCC2E2)
    )
    androidx.compose.runtime.CompositionLocalProvider(LocalPremiumGraphics provides graphicsMode) {
        MaterialTheme(colorScheme=scheme, typography=Typography()) {
            CompositionLocalProvider(LocalContentColor provides scheme.onBackground) { content() }
        }
    }
}

class MainActivity:ComponentActivity() {
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor=android.graphics.Color.rgb(16,18,20)
        window.navigationBarColor=android.graphics.Color.rgb(16,18,20)
        setContent {
            val vm: KarmanViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
            val snapshot by vm.snapshot.collectAsState()
            val dark = snapshot.settings.themeMode == "DARK" ||
                (snapshot.settings.themeMode == "SYSTEM" &&
                    androidx.compose.foundation.isSystemInDarkTheme())
            SideEffect {
                window.statusBarColor = if(dark) android.graphics.Color.rgb(8,12,28)
                    else android.graphics.Color.rgb(240,238,255)
                window.navigationBarColor = if(dark) android.graphics.Color.rgb(8,12,28)
                    else android.graphics.Color.rgb(240,238,255)
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility = if(dark) 0 else
                    (android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                        android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)
            }
            KarmanTheme(snapshot.settings.themeMode,snapshot.settings.graphicsMode) { KarmanApp(vm) }
        }
    }
}

private val tabs=listOf("Главная","История","План","Счета","Ещё")
private val tabIcons=listOf(Icons.Default.Home,Icons.Default.ReceiptLong,Icons.Default.CalendarMonth,
    Icons.Default.AccountBalanceWallet,Icons.Default.MoreHoriz)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun KarmanApp(vm:KarmanViewModel=viewModel()) {
    val s by vm.snapshot.collectAsState()
    val issue by vm.issue.collectAsState()
    // Refresh date-driven values when the app returns to foreground after midnight.
    var currentDay by remember { mutableStateOf(LocalDate.now()) }
    val pager=rememberPagerState(pageCount={tabs.size})
    var quickId by rememberSaveable { mutableStateOf<Long?>(null) }
    val quick=s.templates.firstOrNull{it.id==quickId}
    val quickWriter=rememberFormSave(vm)
    var quickKind by rememberSaveable { mutableStateOf(Kind.EXPENSE) }
    var showQuick by rememberSaveable { mutableStateOf(false) }
    var analyticsActive by remember { mutableStateOf(false) }
    val snackbar=remember { SnackbarHostState() }
    val scope=rememberCoroutineScope()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        currentDay=LocalDate.now()
        vm.refreshScheduled()
    }
    LaunchedEffect(issue) { if(issue!=null) { snackbar.showSnackbar(issue?:"Ошибка"); vm.dismissIssue() } }
    BackHandler(enabled=true) {
        when { showQuick->{showQuick=false;quickId=null}
            pager.currentPage!=0->pager.requestScrollToPage(0)
            else -> Unit // Never exit when already on root.
        }
    }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    PremiumAppBackground(Modifier.matchParentSize())
    Scaffold(
        containerColor=Color.Transparent,
        contentColor=MaterialTheme.colorScheme.onBackground,
        snackbarHost={SnackbarHost(snackbar)},
        floatingActionButton={
            // Home already has four prominent actions; avoid covering the Goals card.
            if(pager.currentPage==2 || (pager.currentPage==1 && !analyticsActive)) FloatingActionButton(
                onClick={quickId=null;quickKind=Kind.EXPENSE;showQuick=true},
                containerColor=MaterialTheme.colorScheme.primary, contentColor=MaterialTheme.colorScheme.onPrimary,
                shape=RoundedCornerShape(18.dp)) {Icon(Icons.Default.Add,"Новая операция")}
        },
        bottomBar={NavigationBar(containerColor=MaterialTheme.colorScheme.surface) {
            tabs.forEachIndexed { i,name ->
                NavigationBarItem(selected=pager.currentPage==i,
                    onClick={pager.requestScrollToPage(i)},
                    label={Text(name,maxLines=1)},
                    icon={Icon(tabIcons[i],contentDescription=name)},
                    colors=NavigationBarItemDefaults.colors(selectedIconColor=MaterialTheme.colorScheme.onPrimary,selectedTextColor=MaterialTheme.colorScheme.primary,
                        indicatorColor=MaterialTheme.colorScheme.primary,
                        unselectedIconColor=MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor=MaterialTheme.colorScheme.onSurfaceVariant))
            }
        }}
    ) {padding ->
        HorizontalPager(state=pager,modifier=Modifier.fillMaxSize().padding(padding),
            beyondViewportPageCount=0) {page ->
            when(page) {
                0->HomeTab(s,vm,currentDay,onQuick={ template->
                    if(template.amountMinor>0) quickWriter.submit {vm.income(template.kind,template.accountId,template.amountMinor,template.category,"",tagIds=template.tagIds)}
                    else {quickId=template.id;showQuick=true}
                },onNavigate={pager.requestScrollToPage(it)},onNewOperation={kind ->
                    quickId=null;quickKind=kind;showQuick=true
                })
                1->HistoryTab(s,vm,currentDay,onAnalyticsModeChange={analyticsActive=it})
                2->PlansTab(s,vm)
                3->AccountsTab(s,vm)
                else->SettingsTab(s,vm)
            }
        }
    }
    if(showQuick) QuickEntrySheet(s,vm,quick,defaultKind=quickKind,onClose={showQuick=false;quickId=null})
    }
}

@Composable
fun TitleBar(title:String,subtitle:String?=null) {
    Column(Modifier.fillMaxWidth().padding(top=18.dp,bottom=12.dp)) {
        Text(title,style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)
        if(subtitle!=null) Text(subtitle,color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodyMedium)
    }
}
@Composable
fun KCard(modifier:Modifier=Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier=modifier,colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface),
        shape=RoundedCornerShape(20.dp)) { Column(Modifier.fillMaxWidth().padding(17.dp),content=content) }
}
@Composable
fun KTitle(text:String,modifier:Modifier=Modifier) { Text(text,modifier,color=MaterialTheme.colorScheme.onSurfaceVariant,
    style=MaterialTheme.typography.labelLarge) }
@Composable
fun MoneyLine(amount:Long,currency:String,large:Boolean=false,color:Color?=null) {
    Text(Money.text(amount,currency),color=color?:MaterialTheme.colorScheme.onSurface,fontWeight=FontWeight.SemiBold,
        style=if(large) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium)
}
@Composable
fun EmptyText(text:String) { Text(text,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(vertical=22.dp)) }

@Composable
fun HomeTab(s:Snapshot,vm:KarmanViewModel,today:LocalDate,onQuick:(Template)->Unit,
            onNavigate:(Int)->Unit,onNewOperation:(String)->Unit) {
    PremiumHomeTab(s,vm,today,onQuick,onNavigate,onNewOperation)
}

@Composable
fun TransactionRow(e:Entry,s:Snapshot,modifier:Modifier=Modifier, trailing: (@Composable () -> Unit)?=null) {
    val incoming=e.kind in listOf(Kind.INCOME,Kind.COUPON,Kind.SELL) || (e.kind==Kind.ADJUSTMENT && e.amountMinor>0)
    val account=s.accounts.find{it.id==e.fromAccount}
    val catalog=s.categories.firstOrNull { it.kind==e.kind && it.name==e.category }
    KCard(modifier) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Box(Modifier.size(40.dp),contentAlignment=Alignment.Center) {
                Icon(catalog?.let {walletCategoryIcon(it.iconKey)} ?: when(e.kind){
                    Kind.TRANSFER->Icons.Default.SwapHoriz;Kind.BUY,Kind.SELL->Icons.Default.TrendingUp;
                    Kind.COUPON->Icons.Default.Payments;else->if(incoming)Icons.Default.ArrowDownward else Icons.Default.ArrowUpward},
                    null,tint=catalog?.let {walletCategoryColor(it.colorHex)} ?: if(incoming) Green else Accent)
            }
            Column(Modifier.weight(1f)) {
                Text(e.category.ifEmpty {if(incoming) "Доход" else "Расход"},fontWeight=FontWeight.Medium)
                Text("${e.day} · ${account?.name?:"Счёт"}${if(e.kind==Kind.TRANSFER) " → "+s.accounts.firstOrNull{it.id==e.toAccount}?.name.orEmpty() else ""}${if(e.note.isNotBlank()) " · ${e.note}" else ""}${if(e.tags.isNotEmpty()) " · ${e.tags.take(3).joinToString(" ") { "#$it" }}" else ""}",
                    color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall,maxLines=2,overflow=TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment=Alignment.End) {
                Text("${if(incoming)"+" else "−"}${Money.text(kotlin.math.abs(e.amountMinor),account?.currency?:"RUB")}",
                    color=if(incoming)Green else MaterialTheme.colorScheme.onSurface,fontWeight=FontWeight.SemiBold)
                if(e.kind==Kind.TRANSFER) Text("Зачислено: ${Money.text(e.toAmountMinor?:0L,s.accounts.firstOrNull{it.id==e.toAccount}?.currency?:"RUB")}",style=MaterialTheme.typography.labelSmall)
                if(account?.currency!="RUB") Text(Money.text(e.baseMinor,"RUB"),color=MaterialTheme.colorScheme.onSurfaceVariant,
                    style=MaterialTheme.typography.labelSmall)
            }
            if(trailing!=null) trailing()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryTab(s:Snapshot,vm:KarmanViewModel,today:LocalDate,
               onAnalyticsModeChange:(Boolean)->Unit) {
    var filter by remember {mutableStateOf("ALL")}
    var chosenId by rememberSaveable {mutableStateOf<Long?>(null)}
    val chosen=s.entries.firstOrNull{it.id==chosenId}
    val originalChosen=remember(chosenId){chosen}
    var editing by rememberSaveable {mutableStateOf(false)}
    var pendingDelete by remember {mutableStateOf<Entry?>(null)}
    var editedCategory by rememberSaveable {mutableStateOf("")}
    var editedNote by rememberSaveable {mutableStateOf("")}
    var editedDate by rememberSaveable {mutableStateOf("")}
    var editedTagIds by rememberSaveable {mutableStateOf<List<Long>>(emptyList())}
    var tagFilter by remember {mutableStateOf<Long?>(null)}
    var editedAmount by rememberSaveable {mutableStateOf("")}
    var editedCredit by rememberSaveable {mutableStateOf("")}
    val editWriter=rememberFormSave(vm)
    var editError by remember {mutableStateOf<String?>(null)}
    var category by remember {mutableStateOf<String?>(null)}
    var search by remember { mutableStateOf("") }
    var showSearch by remember {mutableStateOf(false)}
    var selectedMode by rememberSaveable {mutableStateOf("OPERATIONS")}
    LaunchedEffect(selectedMode) { onAnalyticsModeChange(selectedMode=="ANALYTICS") }
    var monthKey by rememberSaveable {mutableStateOf(YearMonth.from(today).toString())}
    var selectedAccount by rememberSaveable {mutableStateOf("ALL")}
    var monthMenu by remember {mutableStateOf(false)}
    var accountMenu by remember {mutableStateOf(false)}
    val month=YearMonth.parse(monthKey)
    val historyMonths=remember(s.entries,today){((0L..11L).map{YearMonth.from(today).minusMonths(it)} + s.entries.map{YearMonth.from(LocalDate.parse(it.day))}).distinct().sortedDescending()}
    val ru=java.util.Locale.forLanguageTag("ru-RU")
    val accountIds=remember(s.accounts,selectedAccount) {when {
        selectedAccount=="ALL" -> null
        selectedAccount.startsWith("BANK:") -> s.accounts.filter {
            it.bankGroup==selectedAccount.removePrefix("BANK:") }.map {it.id}.toSet()
        selectedAccount.startsWith("ACCOUNT:") -> setOfNotNull(
            selectedAccount.removePrefix("ACCOUNT:").toLongOrNull())
        else -> null
    }}
    val accountLabel=remember(s.accounts,selectedAccount) {when {
        selectedAccount=="ALL" -> "Счета и карты"
        selectedAccount.startsWith("BANK:") -> selectedAccount.removePrefix("BANK:")
        else -> s.accounts.find { "ACCOUNT:${it.id}"==selectedAccount }?.name ?: "Счета и карты"
    }}
    val rows=remember(s.entries,s.accounts,s.tags,filter,category,tagFilter,search,month,accountIds) {
        val needle=search.trim()
        val accountNames=s.accounts.associate { it.id to it.name }
        s.entries.filter { e ->
            (accountIds==null || e.fromAccount in accountIds ||
                (e.kind==Kind.TRANSFER && e.toAccount in accountIds)) &&
                e.day.startsWith(month.toString()) &&
                (filter=="ALL" || filter=="IN" && e.kind in listOf(Kind.INCOME,Kind.COUPON,Kind.SELL) ||
                    filter=="OUT" && e.kind in listOf(Kind.EXPENSE,Kind.BUY)) &&
                (category==null || e.category==category) &&
                (tagFilter==null || e.tags.any { tag -> s.tags.any { it.id==tagFilter && it.name==tag } }) &&
                (needle.isEmpty() || e.category.contains(needle,ignoreCase=true) ||
                    e.tags.any { it.contains(needle,ignoreCase=true) } ||
                    e.note.contains(needle,ignoreCase=true) ||
                    e.day.contains(needle,ignoreCase=true) ||
                    (accountNames[e.fromAccount]?.contains(needle,ignoreCase=true)==true))
        }.sortedWith(compareByDescending<Entry> {it.day}.thenByDescending {it.id})
    }
    val dailyTotals=remember(rows) { rows.groupBy { it.day }.mapValues { (_, dayRows) ->
        dayRows.sumOf { row -> when(row.kind) {
            Kind.INCOME -> row.baseMinor
            Kind.EXPENSE -> -row.baseMinor
            Kind.ADJUSTMENT -> row.baseMinor
            else -> 0L
        } }
    } }
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(horizontal=18.dp,vertical=8.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item(key="history_header") {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Text("Операции",style=MaterialTheme.typography.headlineMedium,
                    fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
                IconButton(onClick={showSearch=!showSearch}) {
                    Icon(Icons.Default.Search,contentDescription="Поиск")
                }
            }
        }
        item(key="history_selectors") {
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Box {
                    FilterChip(selected=true,onClick={monthMenu=true},
                        label={Text(month.format(java.time.format.DateTimeFormatter.ofPattern("LLLL yyyy",ru)))},
                        trailingIcon={Icon(Icons.Default.ArrowDropDown,null)})
                    DropdownMenu(expanded=monthMenu,onDismissRequest={monthMenu=false}) {
                        historyMonths.forEach {m->
                            DropdownMenuItem(text={Text(m.format(java.time.format.DateTimeFormatter.ofPattern("LLLL yyyy",ru)))},
                                onClick={monthKey=m.toString();monthMenu=false;category=null})
                        }
                    }
                }
                Box {
                    FilterChip(selected=selectedAccount!="ALL",onClick={accountMenu=true},
                        label={Text(accountLabel,maxLines=1)},trailingIcon={Icon(Icons.Default.ArrowDropDown,null)})
                    DropdownMenu(expanded=accountMenu,onDismissRequest={accountMenu=false}) {
                        DropdownMenuItem(text={Text("Все счета")},onClick={selectedAccount="ALL";accountMenu=false})
                        s.accounts.map {it.bankGroup.trim()}.filter {it.isNotBlank()}.distinct().forEach {name ->
                            DropdownMenuItem(text={Text("Банк: $name")},onClick={selectedAccount="BANK:$name";accountMenu=false})
                        }
                        s.accounts.forEach {account->
                            DropdownMenuItem(text={Text("${account.name} · ${account.currency}")},
                                onClick={selectedAccount="ACCOUNT:${account.id}";accountMenu=false})
                        }
                    }
                }
            }
        }
        item(key="history_modes") {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("OPERATIONS" to "Операции","ANALYTICS" to "Аналитика").forEachIndexed {index,(key,label)->
                    SegmentedButton(shape=SegmentedButtonDefaults.itemShape(index=index,count=2),
                        onClick={selectedMode=key},selected=selectedMode==key) { Text(label) }
                }
            }
        }
        if(selectedMode=="ANALYTICS") {
            item(key="analytics_dashboard") {
                HistoryAnalyticsDashboard(s,month,accountIds,today){name->filter="OUT";category=name;search="";tagFilter=null;selectedMode="OPERATIONS"}
            }
        } else {
            if(showSearch) item(key="history_search") {
                OutlinedTextField(value=search,onValueChange={search=it},
                    modifier=Modifier.fillMaxWidth(),singleLine=true,
                    label={Text("Поиск по операциям")},
                    leadingIcon={Icon(Icons.Default.Search,contentDescription=null)})
            }
            item(key="history_kinds") {
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    listOf("ALL" to "Все","OUT" to "Расходы","IN" to "Доходы").forEach { (k,v)->
                        FilterChip(selected=filter==k,onClick={filter=k;category=null},label={Text(v)})
                    }
                }
            }
            if(s.tags.isNotEmpty()) item(key="history_tags") {
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                    item { FilterChip(selected=tagFilter==null,onClick={tagFilter=null},label={Text("Все теги")}) }
                    items(s.tags,key={it.id}) { tag ->
                        FilterChip(selected=tagFilter==tag.id,onClick={tagFilter=if(tagFilter==tag.id)null else tag.id},
                            label={Text("#${tag.name}")})
                    }
                }
            }
            item(key="history_totals") {
                val expense=rows.filter {it.kind==Kind.EXPENSE}.sumOf {it.baseMinor}
                val income=rows.filter {it.kind==Kind.INCOME}.sumOf {it.baseMinor}
                Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    PremiumGlassPanel(Modifier.weight(1f)) {
                        Text(Money.text(expense,"RUB"),fontWeight=FontWeight.Bold,
                            color=MaterialTheme.colorScheme.onSurface,maxLines=1)
                        Text("Расходы",color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    PremiumGlassPanel(Modifier.weight(1f)) {
                        Text(Money.text(income,"RUB"),fontWeight=FontWeight.Bold,
                            color=MaterialTheme.colorScheme.onSurface,maxLines=1)
                        Text("Доходы",color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if(filter=="OUT") item(key="history_categories") {
                val groups=rows.filter{it.kind==Kind.EXPENSE}
                    .groupBy{it.category}.mapValues{it.value.sumOf {e->e.baseMinor}}
                    .toList().sortedByDescending{it.second}
                PremiumGlassPanel {
                    Text("Расходы по категориям",fontWeight=FontWeight.SemiBold)
                    if(groups.isEmpty()) EmptyText("Нет расходов за выбранный месяц")
                    groups.take(7).forEach { (name,total) ->
                        val max=groups.firstOrNull()?.second?.coerceAtLeast(1L) ?: 1L
                        Column(Modifier.fillMaxWidth().clickable {category=if(category==name)null else name}.padding(vertical=5.dp)) {
                            Row { Text(name,modifier=Modifier.weight(1f));Text(Money.text(total,"RUB")) }
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(progress={ (total.toFloat()/max).coerceIn(0f,1f) },
                                modifier=Modifier.fillMaxWidth(),color=MaterialTheme.colorScheme.primary,
                                trackColor=MaterialTheme.colorScheme.surfaceVariant)
                        }
                    }
                    if(category!=null) TextButton(onClick={category=null}) {Text("Сбросить категорию")}
                }
            }
            if(rows.isEmpty()) item(key="history_empty") { EmptyText("Операций за выбранный период нет") }
            rows.forEachIndexed {index,e->
                if(index==0 || rows[index-1].day!=e.day) {
                    item(key="day_${e.day}") {
                        val dateLabel=runCatching {LocalDate.parse(e.day)}.getOrNull()?.let {d ->
                            when(d) {today->"Сегодня";today.minusDays(1)->"Вчера";else->d.toString()}
                        } ?: e.day
                        val dailyTotal=dailyTotals[e.day] ?: 0L
                        Row(Modifier.fillMaxWidth().padding(top=10.dp),verticalAlignment=Alignment.CenterVertically) {
                            Text(dateLabel,modifier=Modifier.weight(1f),fontWeight=FontWeight.SemiBold,
                                style=MaterialTheme.typography.titleMedium)
                            Text(Money.text(dailyTotal,"RUB"),color=MaterialTheme.colorScheme.onSurfaceVariant,
                                style=MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                item(key="entry_${e.id}") {
                    TransactionRow(e,s,Modifier.clickable {
                        chosenId=e.id;editing=false;editedCategory=e.category;editedNote=e.note;editedDate=e.day
                        editedAmount=moneyValue(e.amountMinor);editedCredit=e.toAmountMinor?.let(::moneyValue).orEmpty();editWriter.clearError()
                        editedTagIds=s.tags.filter { it.name in e.tags }.map { it.id };editError=null
                    })
                }
            }
            item(key="history_bottom") {Spacer(Modifier.height(90.dp))}
        }
    }
    if(chosen!=null && !editing) AlertDialog(onDismissRequest={chosenId=null},
        title={Text(chosen?.category?:"Операция")},
        text={Text("${chosen?.day}\n${chosen?.note.orEmpty()}")},
        confirmButton={
            Row {
                if(chosen?.kind in listOf(Kind.EXPENSE,Kind.INCOME,Kind.TRANSFER,Kind.ADJUSTMENT))
                    TextButton(onClick={editing=true}) {Text("Изменить")}
                if(chosen?.kind in listOf(Kind.EXPENSE,Kind.INCOME,Kind.TRANSFER,Kind.ADJUSTMENT))
                    TextButton(onClick={pendingDelete=chosen;chosenId=null}) {Text("Удалить",color=MaterialTheme.colorScheme.error)}
            }
        },dismissButton={TextButton(onClick={chosenId=null}){Text("Закрыть")}})
    if(pendingDelete!=null) AlertDialog(onDismissRequest={if(!editWriter.busy)pendingDelete=null},
        title={Text("Удалить операцию?")},
        text={Text("Запись исчезнет из истории, а баланс будет пересчитан.")},
        confirmButton={TextButton(enabled=!editWriter.busy,onClick={editWriter.submit(onSuccess={pendingDelete=null}){vm.deleteEntry(requireNotNull(pendingDelete).id)}}) {
            Text("Удалить",color=MaterialTheme.colorScheme.error)
        }},dismissButton={TextButton(enabled=!editWriter.busy,onClick={pendingDelete=null}){Text("Отмена")}})
    if(chosen!=null && editing) ActionDialog("Изменить операцию",onClose={chosenId=null;editing=false},saving=editWriter.busy,error=editWriter.error,
        submit={editWriter.submit(onSuccess={chosenId=null;editing=false}){
            vm.editEntry(requireNotNull(originalChosen),Money.parse(editedAmount),editedCredit.takeIf{it.isNotBlank()}?.let(Money::parse),editedCategory,editedNote,LocalDate.parse(editedDate),editedTagIds)
        }}) {
        val row=requireNotNull(chosen)
        if(row.kind==Kind.ADJUSTMENT) SimpleText("Изменение баланса (+/−)",editedAmount,{editedAmount=it})
        else AmountInput("Сумма операции",editedAmount,{editedAmount=it})
        if(row.kind==Kind.TRANSFER && s.accounts.first{it.id==row.fromAccount}.currency!=s.accounts.first{it.id==row.toAccount}.currency)
            AmountInput("Сумма зачисления",editedCredit,{editedCredit=it})
        if(row.kind in listOf(Kind.EXPENSE,Kind.INCOME)) {
            SimpleText("Категория",editedCategory,{editedCategory=it})
            Text("Теги");TagChipSelector(s.tags,editedTagIds){id->editedTagIds=if(id in editedTagIds)editedTagIds-id else(editedTagIds+id).take(12)}
        }
        SimpleText("Комментарий",editedNote,{editedNote=it})
        SimpleText("Дата (ГГГГ-ММ-ДД)",editedDate,{editedDate=it})
        Text("При изменении суммы будет пересчитан связанный счёт. Другие операции сохранятся.",style=MaterialTheme.typography.bodySmall)
    }
}

private val expenses=listOf("Продукты","Транспорт","Дом","Здоровье","Кафе","Покупки","Связь","Платежи","Другое")
private val incomes=listOf("Зарплата","Подработка","Подарки","Возврат","Другое")

private fun moneyRaw(value:Long):String = if(value==0L) "" else java.math.BigDecimal.valueOf(value,2).toPlainString()
@Composable
fun SimpleText(label:String,value:String,onValue:(String)->Unit,modifier:Modifier=Modifier) {
    OutlinedTextField(enabled=!LocalFormBusy.current,value=value,onValueChange=onValue,label={Text(label)},singleLine=true,modifier=modifier.fillMaxWidth())
}
@Composable
fun AccountChoices(accounts:List<Account>,selected:Long,onChange:(Long)->Unit) {
    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp),
        modifier=Modifier.fillMaxWidth()) {
        items(accounts,key={it.id}) { a->
            FilterChip(enabled=!LocalFormBusy.current,selected=selected==a.id,onClick={onChange(a.id)},label={Text("${a.name} · ${a.currency}")})
        }
    }
}
@Composable
fun PrimaryAction(label:String,click:()->Unit,enabled:Boolean=true) {
    Button(onClick=click,enabled=enabled,modifier=Modifier.fillMaxWidth().height(52.dp),
        shape=RoundedCornerShape(15.dp)) { Text(label,fontWeight=FontWeight.SemiBold) }
}
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun QuickEntrySheet(s:Snapshot,vm:KarmanViewModel,template:Template?,
                    defaultKind:String=Kind.EXPENSE,onClose:()->Unit) {
    val lastExpense=s.entries.firstOrNull{it.kind==Kind.EXPENSE}
    val lastIncome=s.entries.firstOrNull{it.kind==Kind.INCOME}
    val initialKind=template?.kind?:defaultKind
    val recentForKind=if(initialKind==Kind.INCOME) lastIncome else lastExpense
    var kind by rememberSaveable(template?.id,defaultKind){mutableStateOf(initialKind)}
    var amount by rememberSaveable(template?.id){mutableStateOf(moneyRaw(template?.amountMinor?:0))}
    var accountId by rememberSaveable(template?.id,defaultKind) {mutableLongStateOf(template?.accountId?:recentForKind?.fromAccount?:s.accounts.firstOrNull()?.id?:0)}
    var category by rememberSaveable(template?.id,defaultKind) {
        mutableStateOf(template?.category?:recentForKind?.category?:if(initialKind==Kind.INCOME)"Зарплата" else "Продукты")
    }
    var note by rememberSaveable {mutableStateOf("")}
    var selectedTagIds by rememberSaveable(template?.id) {mutableStateOf(template?.tagIds.orEmpty())}
    var creatingCategory by remember {mutableStateOf(false)}
    var creatingTag by remember {mutableStateOf(false)}
    var selectedDay by rememberSaveable {mutableStateOf(LocalDate.now().toString())}
    var extra by rememberSaveable {mutableStateOf(false)}
    var saveTemplate by rememberSaveable {mutableStateOf(false)}
    var templateName by rememberSaveable {mutableStateOf("")}
    var noAmountTemplate by rememberSaveable {mutableStateOf(false)}
    var toAccount by rememberSaveable {mutableLongStateOf(s.accounts.firstOrNull{it.id!=accountId}?.id?:accountId)}
    var toAmount by rememberSaveable {mutableStateOf("")}
    var error by remember {mutableStateOf<String?>(null)}
    val focusRequester=remember{FocusRequester()}
    val writer=rememberFormSave(vm)
    var placed by remember {mutableStateOf(false)}
    LaunchedEffect(placed){if(placed)focusRequester.requestFocus()}
    ModalBottomSheet(onDismissRequest={if(!writer.busy)onClose()},containerColor=MaterialTheme.colorScheme.surface,
        sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        CompositionLocalProvider(LocalFormBusy provides writer.busy) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(androidx.compose.foundation.rememberScrollState())
            .padding(horizontal=20.dp).padding(bottom=30.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(if(template!=null)template.title else "Новая операция",style=MaterialTheme.typography.headlineSmall,
                fontWeight=FontWeight.Bold)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                listOf(Kind.EXPENSE to "Расход",Kind.INCOME to "Доход",Kind.TRANSFER to "Перевод").forEach{(k,name)->
                    FilterChip(selected=kind==k,onClick={
                        kind=k;toAmount=""
                        val last=if(k==Kind.INCOME)lastIncome else lastExpense
                        category=last?.category?:if(k==Kind.INCOME)"Зарплата" else "Продукты"
                        if(last!=null) accountId=last.fromAccount
                        if(toAccount==accountId) toAccount=s.accounts.firstOrNull{it.id!=accountId}?.id?:accountId
                    },label={Text(name)})
                }
            }
            AmountInput("Сумма",amount,{amount=it},Modifier.focusRequester(focusRequester).onGloballyPositioned{placed=true})
            Text("Счёт",color=MaterialTheme.colorScheme.onSurfaceVariant)
            AccountChoices(s.accounts,accountId,{newId ->
                accountId=newId;toAmount=""
                if(toAccount==newId) toAccount=s.accounts.firstOrNull{it.id!=newId}?.id?:newId
            })
            if(kind==Kind.TRANSFER) {
                Text("На счёт",color=MaterialTheme.colorScheme.onSurfaceVariant)
                AccountChoices(s.accounts.filter{it.id!=accountId},toAccount,{toAccount=it;toAmount=""})
                if(s.accounts.find{it.id==accountId}?.currency!=s.accounts.find{it.id==toAccount}?.currency)
                    AmountInput("Зачислится (необязательно)",toAmount,{toAmount=it})
            } else {
                Text("Категория",color=MaterialTheme.colorScheme.onSurfaceVariant)
                val all=s.categories.filter {it.kind==kind}.map {it.name}
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement=Arrangement.spacedBy(7.dp),
                    verticalArrangement=Arrangement.spacedBy(0.dp)) {
                    all.distinct().forEach { name->
                        val definition=s.categories.firstOrNull {it.kind==kind && it.name==name}
                        if(definition!=null) {
                            FilterChip(selected=category==name,onClick={category=name},
                                leadingIcon={Icon(walletCategoryIcon(definition.iconKey),null,
                                    tint=walletCategoryColor(definition.colorHex),modifier=Modifier.size(16.dp))},
                                label={Text(name)})
                        } else FilterChip(selected=category==name,onClick={category=name},label={Text(name)})
                    }
                }
                TextButton(onClick={creatingCategory=true}) {
                    Icon(Icons.Default.Add,null,modifier=Modifier.size(17.dp))
                    Text("Новая категория")
                }
                Text("Теги",color=MaterialTheme.colorScheme.onSurfaceVariant)
                TagChipSelector(s.tags,selectedTagIds) { id ->
                    if(id in selectedTagIds) selectedTagIds=selectedTagIds-id
                    else if(selectedTagIds.size<12) selectedTagIds=selectedTagIds+id
                }
                TextButton(onClick={creatingTag=true}) {
                    Icon(Icons.Default.Add,null,modifier=Modifier.size(17.dp))
                    Text("Новый тег")
                }
            }
            TextButton(onClick={extra=!extra}) {
                Icon(if(extra)Icons.Default.ExpandLess else Icons.Default.ExpandMore,null)
                Text(if(extra)"Скрыть детали" else "Дополнительно: дата, заметка, шаблон")
            }
            if(extra) {
                SimpleText("Дата (ГГГГ-ММ-ДД)",selectedDay,{selectedDay=it})
                SimpleText("Комментарий",note,{note=it})
                if(kind!=Kind.TRANSFER) SimpleText("Своя категория",category,{category=it})
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Checkbox(checked=saveTemplate,onCheckedChange={saveTemplate=it})
                    Text("Сохранить как шаблон")
                }
                if(saveTemplate) {
                    SimpleText("Название шаблона",templateName,{templateName=it})
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Checkbox(checked=noAmountTemplate,onCheckedChange={noAmountTemplate=it})
                        Text("Шаблон без суммы")
                    }
                }
            }
            if(error!=null) Text(error.orEmpty(),color=MaterialTheme.colorScheme.error)
            writer.error?.let{Text(it,color=MaterialTheme.colorScheme.error)}
            PrimaryAction(if(writer.busy)"Сохранение…" else "Сохранить",enabled=!writer.busy,click={writer.submit(onSuccess=onClose){
                val sum=Money.parse(amount);require(sum>0){"Введите сумму больше нуля"}
                require(accountId!=0L);val date=LocalDate.parse(selectedDay)
                if(kind==Kind.TRANSFER){
                    require(s.accounts.size>1&&toAccount!=accountId){"Добавьте второй счёт"}
                    val same=s.accounts.first{it.id==accountId}.currency==s.accounts.first{it.id==toAccount}.currency
                    vm.transfer(accountId,toAccount,sum,if(same)null else toAmount.takeIf{it.isNotBlank()}?.let(Money::parse),date,note)
                }else {
                    require(category.isNotBlank())
                    vm.incomeWithTemplate(kind,accountId,sum,category,note,date,selectedTagIds,template?.id,
                        if(saveTemplate)templateName.ifBlank{category} else null,if(noAmountTemplate)0 else sum)
                }
            }})
        }
        }
    }

    if(creatingCategory) CategoryEditorDialog(original=null,kind=kind,saving=writer.busy,saveError=writer.error,
        onDismiss={creatingCategory=false},onSave={name,color,icon->
            writer.submit(onSuccess={category=name;creatingCategory=false}){vm.saveCategory(null,name,kind,color,icon)}
        })
    if(creatingTag) TagEditorDialog(original=null,saving=writer.busy,saveError=writer.error,onDismiss={creatingTag=false},
        onSave={name,color->writer.submit(onSuccess={creatingTag=false}){vm.saveTag(null,name,color)}})
}
