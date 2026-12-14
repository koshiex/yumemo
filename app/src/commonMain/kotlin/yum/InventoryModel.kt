package yum

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

internal class InventoryModel(
    private val repo: Repository,
    private val clock: () -> LocalDateTime,
) : ViewModel() {
    val stock = repo.stock
    val lookups = repo.lookups
    val provider = repo.provider
    val nav = Navigation()
    var ready by mutableStateOf(false)
        private set

    var message by mutableStateOf<String?>(null)
    var ask by mutableStateOf(false)
    var allowed by mutableStateOf(false)
        private set

    var now by mutableStateOf(clock())
        private set

    private var retry: (() -> Unit)? = null
    var error by mutableStateOf(false)
        private set

    // The Android Activity is shorter lived than this model. Detach its permission launcher
    // when the composition is destroyed and use the new host after recreation.
    private var host: SystemBridge? = null

    fun attach(system: SystemBridge) {
        host = system
    }

    fun detach(system: SystemBridge) {
        if (host === system) host = null
    }

    init {
        load()
    }

    private fun load(): Unit =
        runAction({ load() }) {
            repo.load()
            ready = true
            refresh()
        }

    private fun runAction(again: () -> Unit, action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                retry = again
                error = true
            }
        }
    }

    fun retry() {
        error = false
        val pending = retry
        retry = null
        pending?.invoke()
    }

    override fun onCleared() {
        repo.close()
    }

    fun scan(mark: Mark, sample: List<Int>, suggestions: List<LocalDate>) {
        runAction({ scan(mark, sample, suggestions) }) {
            repo.scan(mark, clock().date, sample, suggestions)
        }
    }

    fun change(transform: (Stock) -> Stock, success: () -> Unit = {}) {
        runAction({ change(transform, success) }) {
            val before = stock.value
            repo.update(transform)
            val after = stock.value
            success()
            if (
                before.rules != after.rules ||
                    before.records != after.records ||
                    before.places != after.places
            ) {
                if (
                    before.items != after.items ||
                        before.rules != after.rules ||
                        before.places != after.places
                )
                    schedule()
            }
        }
    }

    fun refresh() {
        val system = host ?: return
        val previous = now
        now = clock()
        val wasAllowed = allowed
        allowed = system.notificationsAllowed()
        if (!ready) return
        if (wasAllowed != allowed || previous.date != now.date) schedule()
        val ids = system.consumeRoute()?.split(',') ?: return
        val targets = stock.value.records.filter { !it.pending && it.id in ids }
        nav.home()
        if (targets.isEmpty()) {
            message = "Этих упаковок уже нет в списке"
            return
        }
        change({ it.copy(active = targets.first().place) }) {
            if (targets.size == 1) nav.go(Page.Detail(targets.first().id))
            else nav.focusIds = targets.map { it.id }.toSet()
        }
    }

    fun schedule() {
        try {
            host?.schedule(if (allowed) stock.value.alerts(clock()) else emptyList())
        } catch (_: Exception) {
            message = "Проверьте доступ к напоминаниям"
        }
    }

    fun permissions(enable: Boolean) {
        ask = false
        change({ it.copy(rules = it.rules.copy(enabled = enable, asked = true)) }) {
            if (enable && !allowed) host?.requestNotifications()
        }
    }

    fun settings() {
        host?.settings()
    }

    fun commit() {
        val entries = stock.value.draft
        if (entries.isEmpty()) return
        change({ it.commit(clock().date) }) {
            nav.home()
            message = "Добавлено: ${entries.size}"
            ask = !stock.value.rules.asked && entries.any { it.expiry != null }
        }
    }

    fun remove(item: Item) =
        change({ it.remove(item.id) }) {
            nav.home()
            nav.undo = item
        }

    fun save(item: Item, route: Page.Edit) =
        change({ current ->
            current.edit(item.id) { old ->
                item.copy(
                    reviewed = true,
                    anchor = if (item.expiry != old.expiry) clock().date else old.anchor,
                )
            }
        }) {
            nav.back()
            route.remaining.firstOrNull()?.let {
                nav.go(Page.Edit(it, route.remaining.drop(1), true))
            }
            if (item.expiry != null && !item.pending && !stock.value.rules.asked) ask = true
        }
}
