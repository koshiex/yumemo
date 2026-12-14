package yum

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

@Composable
internal fun Scan(stock: Stock, vm: InventoryModel, lens: Lens) {
    val nav = vm.nav
    val provider = vm.provider
    var choosing by remember { mutableStateOf(false) }
    val online = stock.lookupProvider == provider
    if (provider != null && (choosing || (!online && stock.lookupProvider != ""))) {
        LookupChoice(
            provider,
            { choice -> vm.change({ it.copy(lookupProvider = choice) }) { choosing = false } },
        ) {
            if (choosing) choosing = false else nav.requestBack(stock)
        }
        return
    }
    val lookups by vm.lookups.collectAsStateWithLifecycle()
    val drafts = stock.draft
    val todo = drafts.count { it.expiry == null }
    var torch by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf<String?>(null) }
    var known by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("Наведите на квадратный код Data Matrix") }
    var lost by remember { mutableIntStateOf(0) }
    LaunchedEffect(last) {
        delay(5000)
        if (last == null) status = "Поднесите код ближе или поверните упаковку, чтобы убрать блик"
    }
    Column(Modifier.fillMaxSize()) {
        Line {
            Pill("Выйти") { nav.requestBack(stock) }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (provider != null)
                    Pill(if (online) provider else "Без сети", online) { choosing = true }
                else Txt(stock.place.name, 14)
            }
            Pill("Свет", torch) { torch = !torch }
        }
        if (provider != null && stock.places.size > 1)
            Txt(
                "${stock.place.name} · ${stock.place.home}",
                14,
                Muted,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        Box(Modifier.fillMaxWidth().weight(1f).background(Ink), Alignment.Center) {
            lens.Preview(Mode.Scan, torch, nav.exitDraft, Modifier.fillMaxSize()) { shot ->
                val mark = shot.candidate?.first
                if (mark == null) {
                    if (++lost >= 4) last = null
                } else if ((mark.id != last || shot.suggestions.isNotEmpty()) && !nav.exitDraft) {
                    last = mark.id
                    lost = 0
                    val saved = stock.find(mark.id)
                    known = saved?.id
                    if (saved != null) {
                        if (shot.suggestions.isNotEmpty()) {
                            val suggestions = shot.suggestions
                            vm.scan(mark, emptyList(), suggestions)
                        }
                        status =
                            if (saved.pending) "Уже в списке"
                            else "Уже добавлено · ${saved.status(vm.now.date)}"
                    } else {
                        val suggestions = shot.suggestions
                        val expiry = mark.expiry
                        status =
                            when {
                                suggestions.any { it != expiry } ->
                                    "Код считан · проверьте даты с фото"
                                expiry != null -> "Срок найден: ${expiry.printed()}"
                                else -> "Код считан · снимите дату или уточните позже"
                            }
                        vm.scan(mark, shot.sample, suggestions)
                    }
                } else lost = 0
            }
            Box(
                Modifier.fillMaxWidth(.55f)
                    .aspectRatio(1f)
                    .border(2.dp, Mint, androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
            )
        }
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            val latest = last?.let(stock::find)
            val feedback =
                latest?.takeIf { known == null }?.let { it.lookupCaption(lookups[it.id]) }
            Txt(
                feedback ?: status,
                14,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            known?.let(stock::find)?.let { item ->
                Pill("Открыть · ${item.name}") {
                    vm.change({ it.copy(active = item.place) }) {
                        if (item.place != stock.active) nav.home()
                        nav.go(if (item.pending) Page.Edit(item.id) else Page.Detail(item.id))
                    }
                }
            }
            if (drafts.isNotEmpty()) {
                Line {
                    Txt(
                        "В пакете: ${drafts.size} · без даты: $todo",
                        15,
                        modifier = Modifier.weight(1f),
                    )
                    Pill("Разобрать") { nav.go(Page.Review) }
                }
                LazyColumn(Modifier.heightIn(max = 112.dp).tile()) {
                    items(drafts.asReversed(), key = { it.id }) { item ->
                        Line {
                            Box(Modifier.weight(1f)) {
                                ProductLine(item, stock, vm.now.date) { nav.go(Page.Edit(item.id)) }
                            }
                            Pill("Убрать") {
                                vm.change({ it.remove(item.id) }) {
                                    known = null
                                    status = "Убрано из пакета"
                                }
                            }
                        }
                    }
                }
            }
        }
        Bottom {
            Action(
                if (todo == 0) "Добавить: ${drafts.size}" else "Проверить $todo и добавить",
                Modifier.fillMaxWidth(),
                Ink,
                drafts.isNotEmpty(),
            ) {
                if (todo == 0) vm.commit() else nav.go(Page.Review)
            }
        }
    }
}

@Composable
internal fun Review(stock: Stock, vm: InventoryModel) {
    val lookups by vm.lookups.collectAsStateWithLifecycle()
    val draft = stock.draft
    val missing = draft.filter { it.expiry == null }
    val ready = draft - missing.toSet()
    val nav = vm.nav
    Column {
        Box(Modifier.weight(1f)) {
            Scroll {
                Header("Разбор пакета") { nav.requestBack(stock) }
                Txt("${stock.place.home} · ${stock.place.name}", 14, Muted)
                Txt("${ready.size} из ${draft.size} со сроком", 18, display = true)
                if (draft.any { lookups[it.id] is LookupState.Loading }) {
                    Txt(
                        "Ищем данные… Если добавить сейчас, поздние ответы не изменят список.",
                        14,
                        Muted,
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    draft.indices.forEach {
                        Box(
                            Modifier.weight(1f)
                                .height(14.dp)
                                .tile(if (it < ready.size) Mint else Lemon, 3, 0)
                        )
                    }
                }
                if (missing.isNotEmpty()) {
                    Txt("Нужен срок · ${missing.size}", 17, display = true)
                    Action("Распознать даты камерой", Modifier.fillMaxWidth(), Lemon) {
                        nav.go(Page.Edit(missing.first().id, missing.drop(1).map { it.id }, true))
                    }
                }
                listOf(missing, ready).forEachIndexed { index, rows ->
                    if (index == 1 && rows.isNotEmpty())
                        Txt("Готово · ${rows.size}", 17, display = true)
                    rows.forEach { item ->
                        Sheet {
                            ProductLine(item, stock, vm.now.date) { nav.go(Page.Edit(item.id)) }
                            item.lookupCaption(lookups[item.id])?.let { Txt(it, 14, Muted) }
                            Chips {
                                Pill(
                                    if (item.suggestions.isEmpty()) "С этикетки" else "Даты с фото"
                                ) {
                                    nav.go(Page.Edit(item.id, camera = true))
                                }
                                Pill(if (item.expiry == null) "Ввести дату" else "Исправить") {
                                    nav.go(Page.Edit(item.id))
                                }
                                Pill("Убрать") { vm.change({ it.remove(item.id) }) }
                            }
                        }
                    }
                }
                Action("Сканировать ещё", Modifier.fillMaxWidth()) {
                    nav.home()
                    nav.go(Page.Scan)
                }
            }
        }
        Bottom {
            Action(
                if (missing.isEmpty()) "Добавить: ${draft.size}"
                else "Добавить всё и уточнить позже",
                Modifier.fillMaxWidth(),
                Ink,
                draft.isNotEmpty(),
            ) {
                vm.commit()
            }
        }
    }
}
