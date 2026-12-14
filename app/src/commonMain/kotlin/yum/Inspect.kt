package yum

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlinx.coroutines.delay

@Composable
internal fun Learn(id: String?, stock: Stock, vm: InventoryModel, lens: Lens) {
    val item = id?.let(stock::find)
    var shot by remember { mutableStateOf(Shot()) }
    Column(Modifier.fillMaxSize()) {
        Header(item?.name ?: "Знакомство с полками", vm.nav::back)
        Txt(
            if (item == null) "Покажите холодильник целиком. Сохраним цветовые признаки, не фото."
            else "Поместите лицевую сторону упаковки в центр кадра.",
            14,
            modifier = Modifier.padding(12.dp),
        )
        lens.Preview(Mode.Learn, false, false, Modifier.fillMaxWidth().weight(1f)) { shot = it }
        Bottom {
            Action("Запомнить", Modifier.fillMaxWidth(), Mint, shot.sample.isNotEmpty()) {
                val sample = shot
                vm.change(
                    { s ->
                        if (item == null) s.updatePlace { it.copy(scene = sample.frame.scene) }
                        else s.teach(item.gtin, sample.sample)
                    },
                    vm.nav::back,
                )
            }
            Pill("Пропустить", click = vm.nav::back)
        }
    }
}

@Composable
internal fun Inspect(id: String?, stock: Stock, vm: InventoryModel, lens: Lens) {
    val nav = vm.nav
    val today = vm.now.date
    var target by remember { mutableStateOf(id?.let(stock::find)) }
    var query by remember { mutableStateOf("") }
    var selecting by remember { mutableStateOf(false) }
    var correction by remember { mutableStateOf<Patch?>(null) }
    var soon by remember { mutableStateOf(false) }
    var shot by remember { mutableStateOf(Shot()) }
    var chosen by remember { mutableStateOf<Hint?>(null) }
    var rejected by remember { mutableStateOf(setOf<String>()) }
    var checking by remember { mutableStateOf(false) }
    var lost by remember { mutableStateOf(false) }
    val targetId = target?.id
    val visible =
        remember(stock, shot, soon, targetId, rejected, checking) {
            observe(stock, shot.frame)
                .filter { hint ->
                    val i = hint.matches.first()
                    (hint.exact || !checking && i.gtin !in rejected) &&
                        (targetId == null || hint.matches.any { it.id == targetId }) &&
                        (!soon ||
                            targetId != null ||
                            group(i.expiry, today) in setOf(Group.Expired, Group.Today, Group.Soon))
                }
                .sortedBy { it.matches.first().expiry?.toEpochDays() ?: Long.MAX_VALUE }
        }
    LaunchedEffect(visible.isEmpty(), targetId) {
        lost = false
        if (visible.isEmpty()) {
            delay(3500)
            lost = true
        }
    }
    fun rememberHere(item: Item, patch: Patch, exact: Boolean) {
        val sign = Sighting(zoneAt(patch.x, patch.y), vm.now)
        vm.change({ s ->
            val learned = if (exact) s else s.teach(item.gtin, patch.colors)
            if (exact || s.items.count { it.gtin == item.gtin } == 1)
                learned.edit(item.id) { it.copy(last = sign) }
            else learned
        }) {
            vm.message =
                if (exact || stock.items.count { it.gtin == item.gtin } == 1)
                    "Место обновлено: ${sign.zone}"
                else "Товар знаком. Для выбора упаковки покажите код."
            nav.go(Page.Detail(item.id))
        }
    }
    if (selecting) {
        Scroll {
            Header(if (correction != null) "Какой это товар?" else "Что ищем?") {
                selecting = false
                correction = null
            }
            Entry(query, "Найти продукт") { query = it }
            stock.items
                .filter { "${it.name} ${it.brand}".contains(query, true) }
                .forEach { item ->
                    Sheet {
                        ProductLine(item, stock, today) {
                            val fix = correction
                            if (fix != null) rememberHere(item, fix, false)
                            else {
                                target = item
                                selecting = false
                                shot = Shot()
                                rejected = emptySet()
                            }
                        }
                    }
                }
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        Chips {
            Pill("← К списку", click = nav::back)
            Pill(target?.name ?: "Что ищем?") {
                query = ""
                selecting = true
            }
            if (target != null)
                Pill("Обзор") {
                    target = null
                    checking = false
                }
            Pill("Скоро", soon) { soon = !soon }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).background(Ink)) {
            lens.Preview(Mode.Inspect, false, chosen != null, Modifier.fillMaxSize()) {
                if (chosen == null) shot = it
            }
            if (chosen == null) {
                val candidates = visible.take(4)
                val w = minOf(172f, (maxWidth.value - 12f) / 2f)
                val h = 68f * LocalDensity.current.fontScale.coerceAtLeast(1f)
                val pins =
                    placePins(candidates.map { it.point }, maxWidth.value, maxHeight.value, w, h)
                Canvas(Modifier.fillMaxSize()) {
                    pins.forEach { pin ->
                        val point = candidates[pin.index].point
                        val center = Offset(point.x * size.width, point.y * size.height)
                        val label =
                            Offset((pin.left + w / 2).dp.toPx(), (pin.top + h / 2).dp.toPx())
                        drawLine(Ink, center, label, 6.dp.toPx())
                        drawLine(Mint, center, label, 3.dp.toPx())
                        drawCircle(Ink, 10.dp.toPx(), center)
                        drawCircle(Mint, 7.dp.toPx(), center)
                        if (targetId != null)
                            drawCircle(Mint, 54.dp.toPx(), center, style = Stroke(3.dp.toPx()))
                    }
                }
                pins.forEach { pin ->
                    val hint = candidates[pin.index]
                    val item = hint.matches.first()
                    val label =
                        when {
                            hint.exact -> "✓ ${item.label(stock)}"
                            hint.matches.size > 1 -> "? ${item.name} · ${hint.matches.size} уп."
                            else -> "? ${item.name}"
                        }
                    Column(
                        Modifier.offset(pin.left.dp, pin.top.dp)
                            .size(w.dp, h.dp)
                            .tile(group(item.expiry, today).tone, 14, 2)
                            .clickable(role = Role.Button) { chosen = hint }
                            .padding(horizontal = 9.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            label,
                            color = Ink,
                            fontSize = 14.sp,
                            lineHeight = 17.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Txt(
                            (if (hint.matches.size > 1) "Ближайший: " else "") + item.status(today),
                            13,
                        )
                    }
                }
            }
        }
        Column(
            Modifier.fillMaxWidth()
                .heightIn(max = 300.dp)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val hint = chosen
            if (hint == null) {
                val last = target?.last
                if (last != null && visible.isEmpty()) {
                    val familiar = distance(stock.place.scene, shot.frame.scene) < 18
                    val arrow =
                        if (!familiar) ""
                        else
                            when {
                                "справа" in last.zone -> "→ "
                                "слева" in last.zone -> "← "
                                else -> ""
                            }
                    Txt("${arrow}Здесь видели раньше: ${last.zone} · ${last.at.friendly()}", 14)
                }
                Txt(
                    when {
                        checking -> "Покажите квадратный код на этикетке"
                        visible.isNotEmpty() ->
                            "В кадре: ${visible.size} · ? — похоже, ✓ — код совпал"
                        shot.frame.codes.isNotEmpty() -> "Не вижу эту упаковку в выбранном списке"
                        lost -> "Упаковку не видно. Проверьте за бутылками или покажите дверцу."
                        else -> "Покажите полки целиком"
                    },
                    15,
                )
                if (visible.isNotEmpty())
                    Chips {
                        visible.forEach { result ->
                            Pill(result.matches.first().label(stock)) { chosen = result }
                        }
                    }
                Chips {
                    if (checking) Pill("Отмена") { checking = false }
                    else Pill("Проверить по коду") { checking = true }
                    Pill("Найти вручную") { selecting = true }
                    if (visible.isEmpty() && shot.frame.codes.isNotEmpty())
                        Pill("Добавить") { nav.go(Page.Scan) }
                    if (lost)
                        Pill("Искать снова") {
                            rejected = emptySet()
                            lost = false
                        }
                }
            } else {
                val first = hint.matches.first()
                val sample =
                    hint.point.let { p ->
                        if (p.colors.isNotEmpty()) p
                        else
                            shot.frame.patches.minByOrNull {
                                abs(it.x - p.x) + abs(it.y - p.y)
                            } ?: p
                    }
                if (hint.exact) first.purchased?.let { Txt("Куплено · ${it.printed()}", 14) }
                Txt(
                    when {
                        hint.exact -> "Та самая · ${first.label(stock)} · ${first.status(today)}"
                        hint.matches.size > 1 ->
                            "Похожих упаковок: ${hint.matches.size}. Какая именно — скажет код."
                        else -> "Похоже на ${first.name}? ${first.status(today)} · по реестру"
                    }
                )
                first.last?.let { Txt("Было: ${it.zone} · ${it.at.friendly()}", 14, Muted) }
                Txt("Сейчас в кадре: ${hint.zone}. Сверьте полку перед сохранением.", 14)
                if (hint.exact || hint.matches.size == 1)
                    Action("Да, здесь · запомнить", Modifier.fillMaxWidth(), Mint) {
                        rememberHere(first, sample, hint.exact)
                    }
                hint.matches.forEach { entry ->
                    Pill("${entry.label(stock)} · ${entry.expiry?.printed() ?: "Уточнить срок"}") {
                        nav.go(
                            if (entry.expiry == null) Page.Edit(entry.id) else Page.Detail(entry.id)
                        )
                    }
                }
                Chips {
                    if (!hint.exact) {
                        Pill("Проверить по коду") {
                            checking = true
                            chosen = null
                        }
                        Pill("Не этот товар") {
                            correction = sample
                            query = ""
                            selecting = true
                            chosen = null
                        }
                    }
                    Pill("Пропустить") {
                        rejected += first.gtin
                        chosen = null
                    }
                }
            }
        }
    }
}
