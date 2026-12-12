package com.mamoro.karman

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Bank groups are presentation-only; each child is an independent ledger account. */
private data class AccountSection(
    val key: String,
    val bankName: String?,
    val currency: String,
    val accounts: List<Account>
)

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AccountsTab(s:Snapshot,vm:KarmanViewModel) {
    val writer=rememberFormSave(vm)
    var correctingId by rememberSaveable {mutableStateOf<Long?>(null)}
    var dialog by rememberSaveable {mutableStateOf("")}
    var name by rememberSaveable {mutableStateOf("")}
    var currency by rememberSaveable {mutableStateOf("RUB")}
    var initial by rememberSaveable {mutableStateOf("")}
    var bankGroup by rememberSaveable { mutableStateOf("") }
    var cardLast4 by rememberSaveable { mutableStateOf("") }
    var chosenAccountId by rememberSaveable {mutableStateOf<Long?>(null)}
    val chosenAccount=s.accounts.firstOrNull{it.id==chosenAccountId}
    var pendingDelete by remember {mutableStateOf<Account?>(null)}
    var error by remember {mutableStateOf<String?>(null)}
    fun start(d:String) {writer.clearError();dialog=d;name="";initial="";bankGroup="";cardLast4="";error=null}
    val sections = remember(s.accounts) {
        buildList {
            s.accounts.filter { it.bankGroup.isNotBlank() }
                .groupBy { it.bankGroup.lowercase() to it.currency }
                .forEach { (bankCurrency, members) ->
                    val (_, unit) = bankCurrency
                    val bank=members.first().bankGroup
                    add(AccountSection("bank:${bank.lowercase()}:$unit",bank,unit,members.sortedBy { it.id }))
                }
            s.accounts.filter { it.bankGroup.isBlank() }.forEach { a ->
                add(AccountSection("single:${a.id}",null,a.currency,listOf(a)))
            }
        }.sortedWith(compareBy<AccountSection> { it.bankName == null }
            .thenBy { it.bankName.orEmpty().lowercase() }
            .thenBy { it.currency }.thenBy { it.accounts.first().id })
    }
    fun editAccount(a: Account) {
        chosenAccountId=a.id
        name=a.name
        currency=a.currency
        initial=moneyValue(a.openingMinor)
        bankGroup=a.bankGroup
        cardLast4=a.cardLast4
        error=null
        dialog="edit"
    }
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(horizontal=18.dp,vertical=8.dp),
        verticalArrangement=Arrangement.spacedBy(11.dp)) {
        item {TitleBar("Счета","Банки, карты и субсчета")}
        item {TinySection("Денежные счета","+ Счёт"){currency="RUB";start("account")}}
        items(sections,key={it.key}) { section ->
            val members=section.accounts
            if (section.bankName != null) {
                val bankTotal = remember(members,s.entries) {
                    BankSubaccounts.totalNative(members,s.entries)
                }
                val initialTotal = remember(members) { members.sumOf { it.openingMinor } }
                KCard {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Icon(Icons.Default.AccountBalanceWallet, contentDescription=null,
                            tint=MaterialTheme.colorScheme.primary, modifier=Modifier.size(30.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(section.bankName,fontWeight=FontWeight.Bold,
                            style=MaterialTheme.typography.titleLarge,
                            modifier=Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(15.dp))
                    MoneyLine(bankTotal,section.currency,large=true)
                    Spacer(Modifier.height(15.dp))
                    HorizontalDivider(color=MaterialTheme.colorScheme.outline.copy(alpha=0.35f))
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text("Начальные остатки", modifier=Modifier.weight(1f),
                            color=MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(Money.text(initialTotal,section.currency),
                            fontWeight=FontWeight.Medium)
                    }
                    if (section.currency != "RUB") {
                        Spacer(Modifier.height(7.dp))
                        val exchangeRate = java.math.BigDecimal.valueOf(
                            FxRates.basePerNativeMicros(s.settings,section.currency),6)
                            .stripTrailingZeros().toPlainString()
                        Text("1 ${section.currency} = $exchangeRate RUB · курс из «Ещё»",
                            color=MaterialTheme.colorScheme.onSurfaceVariant,
                            style=MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("Карты и субсчета", color=MaterialTheme.colorScheme.onSurfaceVariant,
                        style=MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(7.dp))
                    members.forEachIndexed { index,a ->
                        var expanded by remember(a.id) { mutableStateOf(false) }
                        Row(modifier=Modifier.fillMaxWidth().clickable { editAccount(a) }
                            .padding(vertical=7.dp), verticalAlignment=Alignment.CenterVertically) {
                            Icon(Icons.Default.CreditCard, contentDescription=null,
                                tint=MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier=Modifier.size(22.dp))
                            Spacer(Modifier.width(11.dp))
                            Column(modifier=Modifier.weight(1f)) {
                                Text(a.name,fontWeight=FontWeight.Medium,maxLines=1,
                                    overflow=TextOverflow.Ellipsis)
                                if (a.cardLast4.isNotEmpty() || !a.included) {
                                    Text(listOfNotNull(
                                        a.cardLast4.takeIf { it.isNotEmpty() }?.let { "•• $it" },
                                        if (a.included) null else "вне общего баланса"
                                    ).joinToString(" · "),
                                        color=MaterialTheme.colorScheme.onSurfaceVariant,
                                        style=MaterialTheme.typography.labelSmall)
                                }
                            }
                            Text(Money.text(LedgerMath.accountLocal(a,s.entries),a.currency),
                                fontWeight=FontWeight.SemiBold,maxLines=1,
                                style=MaterialTheme.typography.bodyMedium)
                            Box {
                                IconButton(onClick={expanded=true},modifier=Modifier.size(34.dp)) {
                                    Icon(Icons.Default.MoreVert,contentDescription="Действия со счётом ${a.name}")
                                }
                                DropdownMenu(expanded=expanded,onDismissRequest={expanded=false}) {
                                    DropdownMenuItem(text={Text("Скорректировать баланс")},onClick={expanded=false;correctingId=a.id})
                                    DropdownMenuItem(text={Text("Изменить")},onClick={
                                        expanded=false;editAccount(a)
                                    })
                                    DropdownMenuItem(
                                        text={Text(if(a.included) "Убрать из общего баланса" else "Учитывать в общем балансе")},
                                        onClick={expanded=false;vm.toggleAccount(a.id,!a.included)})
                                    DropdownMenuItem(text={Text("Удалить")},onClick={
                                        expanded=false;pendingDelete=a
                                    })
                                }
                            }
                        }
                        if(index != members.lastIndex) {
                            HorizontalDivider(color=MaterialTheme.colorScheme.outline.copy(alpha=0.16f))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(onClick={
                        currency=section.currency
                        start("account")
                        bankGroup=section.bankName
                    }) { Text("+ Добавить карту / субсчёт") }
                }
            } else {
                val a=members.single()
                KCard {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(a.name,fontWeight=FontWeight.SemiBold)
                            Text("${a.currency} · ${if(a.included)"учитывается" else "вне общего баланса"}",
                                color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        MoneyLine(LedgerMath.accountLocal(a,s.entries),a.currency)
                    }
                    if(a.currency!="RUB") {
                        Text("Исторический эквивалент: ${Money.text(LedgerMath.accountBase(a,s.entries),"RUB")}",
                            style=MaterialTheme.typography.bodySmall,
                            color=MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Курс из «Ещё»: 1 ${a.currency} ≈ ${Money.text(FxRates.toBase(s.settings,a.currency,100L),"RUB")}",
                            style=MaterialTheme.typography.labelSmall,
                            color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(onClick={correctingId=a.id}){Text("Скорректировать баланс")}
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Checkbox(checked=a.included,onCheckedChange={vm.toggleAccount(a.id,it)})
                        Text("В общем балансе",style=MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick={editAccount(a)}) { Text("Изменить") }
                        TextButton(onClick={pendingDelete=a}) {
                            Text("Удалить",color=MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

    }
    if(pendingDelete!=null) {
        val account=pendingDelete!!
        val deletable=AccountRules.canDelete(s,account.id)
        AlertDialog(onDismissRequest={pendingDelete=null},
            title={Text("Удаление счёта")},
            text={Text(if(deletable)
                "Удалить «${account.name}»? Начальный остаток этого счёта исчезнет из общего баланса. Действие нельзя отменить."
                else "Счёт нельзя удалить, пока он связан с операциями, планами или шаблонами, либо это последний счёт. Его можно исключить из общего баланса.")},
            confirmButton={TextButton(enabled=deletable,onClick={writer.submit(onSuccess={pendingDelete=null}){vm.deleteAccount(account.id)}}) {
                Text("Удалить",color=MaterialTheme.colorScheme.error)
            }},
            dismissButton={TextButton(onClick={pendingDelete=null}) {Text("Отмена")}})
    }
    correctingId?.let {key->s.accounts.firstOrNull{it.id==key}?.let {a->BalanceCorrectionDialog(a,s,vm){correctingId=null}}}
    if(dialog.isNotBlank()) ActionDialog(if(dialog=="account")"Новый счёт" else "Изменить счёт",
        onClose={dialog=""},saving=writer.busy,error=writer.error,submit={writer.submit(onSuccess={dialog=""}){
            if(dialog=="account")vm.createAccount(name,currency,initial.takeIf{it.isNotBlank()}?.let(Money::parse)?:0,bankGroup,cardLast4)
            else vm.editAccount(requireNotNull(chosenAccount).id,name,currency,Money.parse(initial),bankGroup,cardLast4)
        }}) {
        when(dialog) {
            "account","edit"->{
                val isEdit=dialog=="edit"
                val hasLinks=isEdit && chosenAccount?.let { AccountRules.hasLinkedData(s,it.id) } == true
                SimpleText("Название счёта",name,{name=it})
                SimpleText("Банк / группа (например, Т-Банк)",bankGroup,{bankGroup=it})
                SimpleText("Последние 4 цифры карты (необязательно)",cardLast4,
                    {cardLast4=it.filter(Char::isDigit).take(4)})
                Text("Разные счета одного банка учитываются отдельно. " +
                    "Последние цифры помогают различать карты.",
                    color=MaterialTheme.colorScheme.onSurfaceVariant,
                    style=MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    listOf("RUB","USD","EUR","BYN").forEach{cur->
                        FilterChip(selected=currency==cur,onClick={currency=cur},enabled=!hasLinks,label={Text(cur)})
                    }
                }
                if(!hasLinks) AmountInput("Начальный остаток",initial,{initial=it})
                else Text("Начальный остаток: ${Money.text(chosenAccount?.openingMinor?:0L,currency)}. Есть связанные операции: валюту и старый начальный остаток менять нельзя; название, банк и последние 4 цифры карты можно.",
                    color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
                if(currency!="RUB") Text("Курс берётся из вкладки «Ещё» и применяется к новым операциям. Исторические суммы не пересчитываются.",
                    color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
            }

        }
        if(error!=null) Text(error.orEmpty(),color=MaterialTheme.colorScheme.error)
    }
}
