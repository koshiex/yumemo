package yum

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalDate

@Composable
internal fun ProductLine(item: Item, stock: Stock, today: LocalDate, click: () -> Unit) {
    val date = item.expiry
    val g = group(date, today)
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = click).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier.widthIn(min = 56.dp)
                .heightIn(min = 56.dp)
                .tile(g.tone, 14, 0, date == null)
                .clearAndSetSemantics { contentDescription = date?.printed() ?: "Без даты" }
                .padding(5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Txt(date?.day?.toString() ?: "?", 19, display = true)
            Txt(
                if (date == null) "дата" else months[date.month.ordinal].take(3),
                12,
                modifier = Modifier.background(Color.White).padding(horizontal = 3.dp),
            )
            if (date != null && date.year != today.year) Txt(date.year.toString(), 12)
        }
        Column(Modifier.weight(1f)) {
            Txt(item.label(stock))
            Txt(
                listOf(
                        if (item.expiry == null && item.suggestions.isNotEmpty())
                            "Проверьте дату с фото"
                        else item.status(today),
                        item.size,
                    )
                    .filter(String::isNotBlank)
                    .joinToString(" · "),
                14,
                Muted,
            )
        }
        Txt("›", 23)
    }
}

@Composable
private fun Empty(scan: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Box(Modifier.size(136.dp).tile(Lemon, 32, 6), Alignment.Center) {
            Box(Modifier.size(66.dp, 103.dp).tile(), Alignment.Center) {
                HorizontalDivider(Modifier.offset(y = (-17).dp), 2.dp, Ink)
                Box(Modifier.offset(10.dp, 15.dp).tile(Tomato, 8, 2).padding(6.dp)) {
                    Txt("15", 15, display = true)
                }
            }
        }
        Txt("Тут пока пусто", 22, display = true)
        Txt(
            "Сканируйте квадратный код на упаковке. Срок можно найти по коду, считать с этикетки или ввести вручную.",
            15,
            Muted,
        )
        Action("Сканировать покупки", Modifier.fillMaxWidth(), Ink, onClick = scan)
        Txt("Без регистрации · реестр на телефоне", 13, Muted)
    }
}

@Composable
private fun Summary(group: Group, count: Int, modifier: Modifier, tap: () -> Unit) {
    Row(
        modifier
            .heightIn(min = 72.dp)
            .tile(group.tone, 20, 4, group == Group.Unknown)
            .clickable(role = Role.Button, onClick = tap)
            .padding(12.dp),
        Arrangement.spacedBy(9.dp),
        Alignment.CenterVertically,
    ) {
        Txt(count.toString(), 28, display = true)
        Txt(
            group.title,
            15,
            modifier = if (group == Group.Unknown) Modifier.background(Color.White) else Modifier,
        )
    }
}

@Composable
internal fun Home(stock: Stock, vm: InventoryModel) {
    val nav = vm.nav
    val today = vm.now.date
    var search by rememberSaveable(stock.active) { mutableStateOf("") }
    var filter by rememberSaveable(stock.active) { mutableStateOf<Group?>(null) }
    val list = rememberLazyListState()
    val entries = stock.items
    val focus = nav.focusIds
    val groups =
        entries
            .filter {
                (focus.isEmpty() || it.id in focus) &&
                    (filter == null || group(it.expiry, today) == filter) &&
                    "${it.name} ${it.brand}".contains(search.trim(), ignoreCase = true)
            }
            .sortedWith(
                compareBy<Item>(
                    { it.expiry ?: LocalDate(9999, 12, 31) },
                    { it.name.lowercase() },
                    { it.added },
                )
            )
            .groupBy { group(it.expiry, today) }
    val counts = entries.groupingBy { group(it.expiry, today) }.eachCount()
    val scan = { nav.go(Page.Scan) }
    val large = LocalDensity.current.fontScale > 1.35f
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f),
            list,
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Line {
                    Column(
                        Modifier.weight(1f).heightIn(min = 48.dp).clickable { nav.go(Page.Places) }
                    ) {
                        if (stock.places.size > 1) Txt(stock.place.home, 13, Muted)
                        Txt(stock.place.name, 21, display = true)
                        Txt(today.heading(), 14, Muted)
                    }
                    Box(
                        Modifier.size(50.dp)
                            .tile(Color.White, 25, 2)
                            .clickable(role = Role.Button) { nav.go(Page.Notifications()) }
                            .semantics { contentDescription = "Напоминания" },
                        Alignment.Center,
                    ) {
                        Canvas(Modifier.size(25.dp)) {
                            val w = size.width
                            val bell =
                                Path().apply {
                                    moveTo(w * .14f, w * .75f)
                                    lineTo(w * .23f, w * .62f)
                                    lineTo(w * .23f, w * .41f)
                                    cubicTo(w * .23f, 0f, w * .77f, 0f, w * .77f, w * .41f)
                                    lineTo(w * .77f, w * .62f)
                                    lineTo(w * .86f, w * .75f)
                                    close()
                                }
                            drawPath(bell, Ink, style = Stroke(2.dp.toPx()))
                            drawLine(
                                Ink,
                                Offset(.42f * w, .9f * w),
                                Offset(.58f * w, .9f * w),
                                2.dp.toPx(),
                            )
                        }
                    }
                }
            }
            if (entries.isNotEmpty())
                item {
                    val keys = Group.entries.filter { it != Group.Later && it in counts }
                    Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
                        keys.chunked(if (large) 1 else 2).forEach { line ->
                            Line {
                                line.forEach { g ->
                                    Summary(g, counts.getValue(g), Modifier.weight(1f)) {
                                        filter = if (g == filter) null else g
                                    }
                                }
                            }
                        }
                    }
                }
            if (stock.draft.isNotEmpty())
                item {
                    Action(
                        "Не разобрано: ${stock.draft.size}   ·   Дальше →",
                        Modifier.fillMaxWidth(),
                        Lilac,
                    ) {
                        nav.go(Page.Review)
                    }
                }
            if (entries.isEmpty() && stock.draft.isEmpty()) item { Empty(scan) }
            if (entries.isNotEmpty()) {
                item { Entry(search, "Найти продукт") { search = it } }
                item {
                    Chips {
                        Pill("Все", filter == null && focus.isEmpty()) {
                            filter = null
                            nav.focusIds = emptySet()
                        }
                        Group.entries
                            .filter { it != Group.Later }
                            .forEach { g -> Pill(g.title, filter == g) { filter = g } }
                    }
                }
                if (focus.isNotEmpty())
                    item { Pill("Из напоминания  ×", true) { nav.focusIds = emptySet() } }
                if (groups.isEmpty())
                    item {
                        Txt("Ничего не найдено")
                        Pill("Сбросить") {
                            filter = null
                            search = ""
                            nav.focusIds = emptySet()
                        }
                    }
                groups.forEach { (g, rows) ->
                    item { Txt("${g.title}   ${rows.size}", 17, display = true) }
                    item {
                        Column(Modifier.fillMaxWidth().tile()) {
                            rows.forEachIndexed { i, item ->
                                if (i != 0) HorizontalDivider()
                                ProductLine(item, stock, today) { nav.go(Page.Detail(item.id)) }
                            }
                        }
                    }
                }
            }
        }
        nav.undo?.let { item ->
            Sheet(Modifier.padding(12.dp), Mint) {
                Txt("Удалено: ${item.name} · напоминания отменены")
                Action("Вернуть") { vm.change({ it.restore(item) }) { nav.undo = null } }
            }
        }
        if (entries.isNotEmpty() || stock.draft.isNotEmpty())
            Bottom {
                Line {
                    Action("Осмотреть", Modifier.weight(1f), Lilac) { nav.go(Page.Inspect()) }
                    Action("+ Добавить", Modifier.weight(1f), Ink, onClick = scan)
                }
            }
    }
}
