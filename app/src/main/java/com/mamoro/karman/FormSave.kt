package com.mamoro.karman

import androidx.compose.runtime.*
import kotlinx.coroutines.*

internal val LocalFormBusy = compositionLocalOf { false }

/** A form closes only after SQLite has committed; failures keep the draft visible. */
class FormSaveState(private val vm:KarmanViewModel,private val scope:CoroutineScope) {
    var busy by mutableStateOf(false);private set
    var error by mutableStateOf<String?>(null);private set
    fun clearError(){if(!busy)error=null}
    fun submit(onSuccess:()->Unit={},action:()->Deferred<Boolean>) {
        if(busy) return
        busy=true;error=null
        scope.launch {
            try {
                if(action().await()) onSuccess() else error=vm.issue.value?:"Не удалось сохранить данные"
            } catch(ex:CancellationException) {throw ex
            } catch(ex:Exception) {error=ex.message?.takeUnless{it=="Failed requirement."}?:"Проверьте обязательные поля, суммы и даты"
            } finally {busy=false}
        }
    }
}
@Composable
fun rememberFormSave(vm:KarmanViewModel):FormSaveState {
    val scope=rememberCoroutineScope()
    return remember(vm,scope){FormSaveState(vm,scope)}
}
