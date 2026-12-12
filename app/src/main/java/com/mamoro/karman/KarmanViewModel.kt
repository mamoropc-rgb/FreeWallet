package com.mamoro.karman

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate

class KarmanViewModel(app: Application): AndroidViewModel(app) {
    private val database=LedgerDb(app)
    private val writeMutex=Mutex()
    private val _snapshot=MutableStateFlow(database.snapshot())
    val snapshot: StateFlow<Snapshot> = _snapshot
    private val _issue=MutableStateFlow<String?>(null)
    val issue:StateFlow<String?> = _issue
    init { execute { database.processAutoPlans() } }
    fun execute(block:()->Unit):Deferred<Boolean> = viewModelScope.async {
        try {
            writeMutex.withLock {
                val fresh=withContext(Dispatchers.IO) { block();database.snapshot() }
                _snapshot.value=fresh;_issue.value=null
            }
            true
        } catch(ex:CancellationException) {throw ex
        } catch(ex:Exception) {_issue.value=ex.message?.takeUnless{it=="Failed requirement."}?:"Проверьте обязательные поля, суммы и даты";false}
    }
    fun refreshScheduled()=execute{database.processAutoPlans()}
    fun dismissIssue(){ _issue.value=null }
    fun income(kind:String,accountId:Long,amount:Long,category:String,note:String,
        day:LocalDate=LocalDate.now(), tagIds:List<Long> = emptyList(),templateId:Long?=null) =
        execute { database.entry(kind,accountId,amount,category,note,day,tagIds=tagIds,templateId=templateId) }
    fun transfer(from:Long,to:Long,amount:Long,toAmount:Long?,date:LocalDate=LocalDate.now(),note:String="") =
        execute { database.entry(Kind.TRANSFER,from,amount,"Перевод",note,date=date,toId=to,toAmount=toAmount) }
    fun editEntryDetails(id:Long,category:String,note:String,day:LocalDate,
        tagIds:List<Long>?=null)=execute{database.editEntryDetails(id,category,note,day,tagIds)}
    fun saveCategory(id:Long?,name:String,kind:String,colorHex:String,iconKey:String)=
        execute { database.saveCategory(id,name,kind,colorHex,iconKey) }
    fun deleteCategory(id:Long)=execute { database.deleteCategory(id) }
    fun saveTag(id:Long?,name:String,colorHex:String)=
        execute { database.saveTag(id,name,colorHex) }
    fun deleteTag(id:Long)=execute { database.deleteTag(id) }
    fun editEntry(old:Entry,amount:Long,credited:Long?,category:String,note:String,date:LocalDate,tagIds:List<Long>) =
        execute { database.editEntry(old.id,amount,credited,category,note,date,tagIds,old) }
    fun correctBalance(accountId:Long,target:Long,note:String,date:LocalDate,expected:Long)=
        execute {database.correctBalance(accountId,target,note,date,expected)}
    fun deleteEntry(id:Long) = execute { database.deleteEntry(id) }
    fun createAccount(name:String,currency:String,opening:Long,bankGroup:String="",last4:String="") =
        execute { database.account(name,currency,opening,bankGroup,last4) }
    fun editAccount(id:Long,name:String,currency:String,opening:Long,bankGroup:String="",last4:String="") =
        execute { database.editAccount(id,name,currency,opening,bankGroup,last4) }
    fun deleteAccount(id:Long) = execute { database.deleteAccount(id) }
    fun toggleAccount(id:Long,include:Boolean)=execute{database.includeAccount(id,include)}
    fun savePlan(id:Long?,name:String,amount:Long,accountId:Long,date:LocalDate,freq:String,auto:Boolean,reserve:Boolean,expectedDue:String?)=
        execute {database.savePlan(id,name,amount,accountId,date,freq,auto,reserve,expectedDue)}
    fun deletePlan(id:Long)=execute {database.deletePlan(id)}
    fun editGoal(id:Long,title:String,target:Long,saved:Long,reserve:Boolean)=execute {database.editGoal(id,title,target,saved,reserve)}
    fun deleteGoal(id:Long)=execute {database.deleteGoal(id)}
    fun deleteBudget(id:Long)=execute {database.deleteBudget(id)}
    fun editTemplate(id:Long,title:String,kind:String,category:String,account:Long,amount:Long,tags:List<Long>)=
        execute {database.editTemplate(id,title,kind,category,account,amount,tags)}
    fun incomeWithTemplate(kind:String,account:Long,amount:Long,category:String,note:String,date:LocalDate,tags:List<Long>,templateId:Long?,newTitle:String?,templateAmount:Long)=
        execute {database.entryWithTemplate(kind,account,amount,category,note,date,tags,templateId,newTitle,templateAmount)}
    fun addGoal(title:String,goal:Long,reserve:Boolean=true)=execute{database.goal(title,goal,reserve)}
    fun saveGoal(id:Long,value:Long)=execute{database.saved(id,value)}
    fun addPlan(name:String,amount:Long,accountId:Long,date:LocalDate,freq:String,auto:Boolean)=
        execute{database.plan(name,amount,accountId,date,freq,auto,true)}
    fun postPlan(id:Long)=execute{database.postPlan(id)}
    fun setBudget(cat:String,limit:Long)=execute{database.budget(cat,limit)}
    fun addTemplate(name:String,kind:String,cat:String,accountId:Long,amount:Long,
        tagIds:List<Long> = emptyList())=execute{database.template(name,kind,cat,accountId,amount,tagIds)}
    fun setTemplateTags(id:Long,tagIds:List<Long>)=execute{database.setTemplateTags(id,tagIds)}
    fun deleteTemplate(id:Long)=execute{database.deleteTemplate(id)}
    fun pref(key:String,value:String)=execute{database.setPreference(key,value)}
    suspend fun export():String=withContext(Dispatchers.IO){database.exportJson()}
    suspend fun exportCsv():String=withContext(Dispatchers.IO){
        CsvHistoryExport.render(database.snapshot())
    }
    fun resetWallet()=execute { database.resetWallet() }
    fun import(content:String)=execute{database.importJson(content)}
    override fun onCleared() { database.close();super.onCleared() }
}
