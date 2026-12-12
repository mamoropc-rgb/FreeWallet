package com.mamoro.karman

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

private val Violet=Color(0xFFA773FF)
private val Mint=Color(0xFF48DBAB)
private val Coral=Color(0xFFFF9E83)
private fun operationCount(count:Int):String {
    val word=when {count%100 in 11..14->"операций";count%10==1->"операция";count%10 in 2..4->"операции";else->"операций"}
    return "$count $word"
}

@Composable
private fun AnalyticsPanel(title:String,content:@Composable ColumnScope.()->Unit) {
    PremiumGlassPanel(Modifier.fillMaxWidth()) {
        Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(title,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
            content()
        }
    }
}
@Composable
private fun PeriodAmount(title:String,amount:Long,color:Color,modifier:Modifier) {
    PremiumGlassPanel(modifier) {
        Text(title,color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(8.dp))
        Text(Money.text(amount,"RUB"),fontSize=21.sp,lineHeight=25.sp,fontWeight=FontWeight.Bold,color=color)
    }
}

/** Exact numbers, the same period for comparisons, and direct access to source operations. */
@Composable
fun HistoryAnalyticsDashboard(s:Snapshot,month:YearMonth,accountIds:Set<Long>?,today:LocalDate,
    onCategoryClick:(String)->Unit={}) {
    val light=MaterialTheme.colorScheme.surface.luminance()>.5f
    val positive=if(light)Color(0xFF087653) else Mint
    val negative=if(light)Color(0xFFAA3C24) else Coral
    val result=remember(s,month,accountIds,today){HistoryAnalytics.calculate(s,month,accountIds,today)}
    var allCategories by rememberSaveable(month.toString()){mutableStateOf(false)}
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            PeriodAmount("Доходы",result.incomeMinor,positive,Modifier.weight(1f))
            PeriodAmount("Расходы",result.spentMinor,negative,Modifier.weight(1f))
        }
        PremiumGlassPanel(Modifier.fillMaxWidth()) {
            Text(if(result.netIncomeMinor>=0)"Остаток от дохода" else "Расходы выше доходов",style=MaterialTheme.typography.labelLarge,
                color=MaterialTheme.colorScheme.onSurfaceVariant)
            Text(Money.text(result.netIncomeMinor,"RUB"),fontSize=29.sp,lineHeight=34.sp,fontWeight=FontWeight.Bold,
                color=if(result.netIncomeMinor>=0)positive else negative)
            Spacer(Modifier.height(8.dp))
            Text("За выбранный месяц${if(month==YearMonth.from(today))" по ${today.dayOfMonth} число" else ""}",style=MaterialTheme.typography.bodySmall)
            HorizontalDivider(Modifier.padding(vertical=10.dp))
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Text("Текущий баланс",Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                Text(Money.text(result.balanceMinor,"RUB"),fontWeight=FontWeight.SemiBold)
            }
        }
        if(result.spentMinor==0L && result.incomeMinor==0L) {
            AnalyticsPanel("Пока нет доходов и расходов") {
                Text("Выберите другой месяц или внесите операцию. Переводы и корректировки баланса учитываются отдельно.",color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            AnalyticsPanel("Как идут расходы") {
                val average=result.averageSpentMinor
                if(average==null)Text("Сравнение появится, когда будет история за предыдущие месяцы.",style=MaterialTheme.typography.bodySmall)
                else {
                    val diff=result.spentMinor-average
                    Text(when{diff>0->"На ${Money.text(diff,"RUB")} выше среднего";diff<0->"На ${Money.text(-diff,"RUB")} ниже среднего";else->"На уровне среднего"},
                        fontWeight=FontWeight.SemiBold,color=if(diff>0)negative else positive)
                    Text("Среднее за ${result.comparisonMonths} мес.: ${Money.text(average,"RUB")} · по ${result.throughDay} число",style=MaterialTheme.typography.bodySmall,
                        color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SpendingPlot(result)
                Text("● Этот месяц${if(average!=null)"     ┄ Среднее за прошлые месяцы" else ""}",color=Violet,style=MaterialTheme.typography.labelSmall)
            }
            AnalyticsPanel("На что ушли деньги") {
                if(result.topCategories.isEmpty())Text("Расходов в этом периоде нет",style=MaterialTheme.typography.bodySmall)
                val visible=if(allCategories)result.topCategories else result.topCategories.take(5)
                visible.forEachIndexed {index,category->
                    val color=s.categories.firstOrNull{it.kind==Kind.EXPENSE&&it.name==category.name}?.let{walletCategoryColor(it.colorHex)}
                        ?: listOf(Violet,Mint,Coral,Color(0xFF78B8FA))[index%4]
                    val share=BigDecimal.valueOf(category.amountMinor).multiply(BigDecimal(100))
                        .divide(BigDecimal.valueOf(result.spentMinor.coerceAtLeast(1)),1,RoundingMode.HALF_UP).stripTrailingZeros().toPlainString().replace('.',',')
                    Column(Modifier.fillMaxWidth().clickable{onCategoryClick(category.name)}.padding(vertical=4.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).background(color,RoundedCornerShape(3.dp)))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(category.name,fontWeight=FontWeight.Medium)
                                Text("${operationCount(category.count)} · $share%",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(Money.text(category.amountMinor,"RUB"),fontWeight=FontWeight.SemiBold)
                        }
                        LinearProgressIndicator(progress={(category.amountMinor.toFloat()/result.spentMinor.coerceAtLeast(1)).coerceIn(0f,1f)},
                            modifier=Modifier.fillMaxWidth().height(5.dp),color=color,trackColor=MaterialTheme.colorScheme.surfaceVariant)
                    }
                }
                if(result.topCategories.size>5)TextButton(onClick={allCategories=!allCategories}){Text(if(allCategories)"Свернуть" else "Показать все категории")}
                if(result.topCategories.isNotEmpty())Text("Нажмите на категорию, чтобы увидеть операции",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if(result.categoryChanges.isNotEmpty())AnalyticsPanel("Что изменилось") {
                Text("Среднее за прошлые месяцы (${result.comparisonMonths}), за такое же число дней",style=MaterialTheme.typography.bodySmall,
                    color=MaterialTheme.colorScheme.onSurfaceVariant)
                result.categoryChanges.take(3).forEach {change->
                    Row(Modifier.fillMaxWidth().clickable{onCategoryClick(change.name)},verticalAlignment=Alignment.CenterVertically) {
                        Text(change.name,Modifier.weight(1f))
                        Text((if(change.differenceMinor>0)"+" else "−")+Money.text(kotlin.math.abs(change.differenceMinor),"RUB"),
                            fontWeight=FontWeight.Medium,color=if(change.differenceMinor>0)negative else positive)
                    }
                }
            }
            if(result.topMerchants.isNotEmpty())AnalyticsPanel("Частые записи") {
                Text("По названиям категорий и комментариям",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                result.topMerchants.take(3).forEach {item->
                    Row(Modifier.fillMaxWidth()) {Column(Modifier.weight(1f)){Text(item.name);Text("${operationCount(item.count)}",style=MaterialTheme.typography.labelSmall)}
                        Text(Money.text(item.amountMinor,"RUB"))}
                }
            }
        }
        Text("Переводы между своими счетами и корректировки баланса не увеличивают доходы и расходы.",
            style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(30.dp))
    }
}

@Composable
private fun SpendingPlot(result:HistoryAnalyticsSummary) {
    val points=result.timeline.take(result.throughDay)
    val maximum=points.maxOfOrNull{maxOf(it.expenseCumulativeMinor,it.averageExpenseCumulativeMinor?:0L)}?.coerceAtLeast(1L)?:1L
    val muted=MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.height(160.dp).width(62.dp),verticalArrangement=Arrangement.SpaceBetween){
            Text(Money.text(maximum,"RUB"),fontSize=9.sp,lineHeight=11.sp,color=muted)
            Text(Money.text(maximum/2,"RUB"),fontSize=9.sp,lineHeight=11.sp,color=muted)
            Text("0 ₽",fontSize=9.sp,color=muted)
        }
        Column(Modifier.weight(1f)) {
            Canvas(Modifier.fillMaxWidth().height(160.dp).semantics{contentDescription="Накопленные расходы: ${Money.text(result.spentMinor,"RUB")}"}){
                val height=size.height-6.dp.toPx();val width=size.width
                for(level in 0..2)drawLine(muted.copy(alpha=.15f),Offset(0f,height*level/2f),Offset(width,height*level/2f),1.dp.toPx())
                fun drawSeries(color:Color,dashed:Boolean,value:(AnalyticsDay)->Long?) {
                    val path=Path();var started=false
                    points.forEach {p->value(p)?.let {amount->
                        val x=(p.day-1).toFloat()/(result.month.lengthOfMonth()-1).coerceAtLeast(1)*width
                        val y=height-(amount.toDouble()/maximum*height).toFloat()
                        if(!started){path.moveTo(x,y);started=true}else path.lineTo(x,y)
                    }}
                    if(started)drawPath(path,color,style=Stroke(2.5.dp.toPx(),pathEffect=if(dashed)PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(),5.dp.toPx()))else null))
                }
                drawSeries(muted.copy(alpha=.7f),true){it.averageExpenseCumulativeMinor}
                drawSeries(Violet,false){it.expenseCumulativeMinor}
                points.lastOrNull()?.let {p->
                    val x=(p.day-1).toFloat()/(result.month.lengthOfMonth()-1)*width
                    val y=height-(p.expenseCumulativeMinor.toDouble()/maximum*height).toFloat()
                    drawCircle(Violet,4.dp.toPx(),Offset(x,y))
                }
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                Text("1",fontSize=10.sp,color=muted);Text("${result.month.lengthOfMonth()}",fontSize=10.sp,color=muted)
            }
        }
    }
}
