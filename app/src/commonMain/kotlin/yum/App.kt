package yum

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import yum.network.MarkZnakSource

@Composable
internal fun App(
    directory: String,
    system: SystemBridge,
    lens: Lens,
    back: @Composable (Boolean, () -> Unit) -> Unit,
) {
    val vm = viewModel {
        InventoryModel(Repository(PrivateFile(directory), MarkZnakSource()), ::nowHere)
    }
    DisposableEffect(vm, system) {
        vm.attach(system)
        onDispose { vm.detach(system) }
    }
    val stock by vm.stock.collectAsStateWithLifecycle()
    var resumed by remember { mutableStateOf(false) }
    val nav = vm.nav
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    LaunchedEffect(resumed, vm.ready) {
        if (resumed && vm.ready) {
            vm.refresh()
            vm.schedule()
            while (true) {
                delay(1500)
                vm.refresh()
            }
        }
    }
    LaunchedEffect(vm.message) {
        if (vm.message != null) {
            delay(2800)
            vm.message = null
        }
    }
    back(nav.page != Page.Home) { nav.requestBack(stock) }
    Theme {
        Column(Modifier.fillMaxSize().background(Ice).safeDrawingPadding().imePadding()) {
            vm.message?.let {
                Txt(it, 15, modifier = Modifier.fillMaxWidth().background(Mint).padding(12.dp))
            }
            if (!vm.ready) Txt("Открываем Yumemo…")
            else
                key(nav.page, stock.active) {
                    when (val page = nav.page) {
                        Page.Home -> Home(stock, vm)
                        Page.Places -> Places(stock, vm)
                        Page.Scan -> Scan(stock, vm, lens)
                        Page.Review -> Review(stock, vm)
                        is Page.Detail -> stock.find(page.id)?.let { Detail(it, stock, vm) }
                        is Page.Edit ->
                            stock.find(page.id)?.let { PackageEditor(it, page, vm, lens) }
                        is Page.Notifications ->
                            NotificationEditor(page.id?.let(stock::find), stock, vm)
                        is Page.Inspect -> Inspect(page.target, stock, vm, lens)
                        is Page.Learn -> Learn(page.id, stock, vm, lens)
                    }
                }
        }
        if (vm.error)
            AlertDialog(
                onDismissRequest = {},
                title = { Txt("Не удалось ${if (vm.ready) "сохранить" else "прочитать"} данные") },
                text = { Txt("Проверьте свободное место на телефоне. Изменение не применено.") },
                confirmButton = { Action("Повторить", onClick = vm::retry) },
            )
        else if (vm.ask)
            AlertDialog(
                onDismissRequest = { vm.permissions(false) },
                title = { Txt("Напоминать о сроках в ${stock.rules.clock}?") },
                text = { Txt("Уведомления работают без сети. Правила можно изменить.") },
                confirmButton = { Action("Включить", color = Mint) { vm.permissions(true) } },
                dismissButton = { Pill("Не сейчас") { vm.permissions(false) } },
            )
        else if (nav.exitDraft) DraftDialog(vm)
    }
}

@Composable
private fun DraftDialog(vm: InventoryModel) {
    var confirm by remember { mutableStateOf(false) }
    val nav = vm.nav
    AlertDialog(
        onDismissRequest = { nav.exitDraft = false },
        title = { Txt(if (confirm) "Удалить черновик?" else "Разбор не закончен") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!confirm)
                    Action("Оставить на потом", Modifier.fillMaxWidth(), Mint, onClick = nav::home)
                Action("Удалить черновик", Modifier.fillMaxWidth(), Tomato) {
                    if (confirm) vm.change({ it.discard() }, nav::home) else confirm = true
                }
            }
        },
        confirmButton = { Pill("Продолжить") { nav.exitDraft = false } },
    )
}
