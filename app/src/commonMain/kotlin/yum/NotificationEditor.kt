package yum

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import kotlinx.datetime.*

private val bandNames =
    listOf("До 3 дней", "4–14 дней", "15–60 дней", "До 6 месяцев", "Дольше 6 месяцев")

private fun offsets(value: String): List<Int>? {
    val parts =
        value.split(',').map {
            it.trim().toIntOrNull()?.takeIf { n -> n in 0..3650 } ?: return null
        }
    return parts.distinct().sortedDescending()
}

private fun localTime(value: String) = runCatching {
    LocalTime.parse(value.trim())
}.getOrNull()?.takeIf { value.trim().length == 5 }

@Composable
internal fun NotificationEditor(item: Item?, stock: Stock, vm: InventoryModel) {
    val nav = vm.nav
    val rules = stock.rules
    var time by remember { mutableStateOf((item?.time ?: rules.clock).toString().take(5)) }
    var bands by remember { mutableStateOf(rules.bands.map { it.joinToString(", ") }) }
    var personal by remember {
        mutableStateOf(item?.custom?.joinToString(", ")?.ifEmpty { "1" } ?: "1")
    }
    var mode by remember {
        mutableIntStateOf(if (item?.custom == null) 0 else if (item.custom!!.isEmpty()) 2 else 1)
    }
    val clock = localTime(time)
    val draftRules =
        rules.copy(clock = clock ?: rules.clock, bands = bands.map { offsets(it).orEmpty() })
    val draftItem =
        item?.copy(
            custom =
                when (mode) {
                    1 -> offsets(personal)
                    2 -> emptyList()
                    else -> null
                },
            time = clock.takeIf { mode == 1 },
        )
    val valid =
        if (item == null) bands.all { offsets(it) != null } && clock != null
        else mode != 1 || clock != null && offsets(personal) != null
    Scroll {
        Header("Напоминания", nav::back)
        Sheet(color = if (rules.enabled && vm.allowed) Mint else Lemon) {
            Txt(
                when {
                    !rules.asked -> "Напоминать о сроках?"
                    !rules.enabled -> "Выключены в приложении"
                    !vm.allowed -> "Телефон запретил уведомления. Сроки видны в списке."
                    else -> "Включены · работают офлайн"
                }
            )
            if (rules.enabled && !vm.allowed) Pill("Открыть настройки", click = vm::settings)
            Pill(if (rules.enabled) "Выключить" else "Включить") { vm.permissions(!rules.enabled) }
        }
        if (item != null) {
            Txt(item.name, 17, display = true)
            listOf("По моим правилам", "Свои напоминания", "Не напоминать").forEachIndexed {
                i,
                title ->
                Pill(title, mode == i) { mode = i }
            }
        } else Txt("Мои правила", 18, display = true)
        if (item == null || mode == 1) {
            Txt("Местное время · ЧЧ:ММ")
            Entry(time, "09:00") { time = it }
            Txt("За сколько дней напомнить? Через запятую. 0 — в день окончания срока.", 14, Muted)
            if (item == null) {
                bandNames.forEachIndexed { i, title ->
                    Txt("Осталось при добавлении: $title", 14)
                    Entry(bands[i], "Дни для интервала «$title»") { text ->
                        bands = bands.toMutableList().also { it[i] = text }
                    }
                }
            } else Entry(personal, "Например, 2, 1, 0") { personal = it }
        }
        if (!valid) Txt("Время в формате 09:00, дни — целые от 0 до 3650", 14)
        else
            Sheet {
                Txt("Предпросмотр", 16, display = true)
                val lines =
                    if (draftItem == null)
                        stock.copy(rules = draftRules.copy(enabled = true)).notices(vm.now).map {
                            "${it.at.friendly()} · ${it.title} · ${it.body}"
                        }
                    else draftItem.times(rules, vm.now).map { it.friendly() }
                if (lines.isEmpty()) Txt("Нет будущих напоминаний", 14, Muted)
                lines.forEach { Txt(it, 14) }
                if (!rules.enabled || !vm.allowed)
                    Txt("Показ только после включения уведомлений", 14, Muted)
            }
        Action("Сохранить", Modifier.fillMaxWidth(), Ink, valid) {
            vm.change(
                { s ->
                    if (draftItem == null) s.copy(rules = draftRules)
                    else
                        s.edit(draftItem.id) {
                            it.copy(custom = draftItem.custom, time = draftItem.time)
                        }
                },
                nav::back,
            )
        }
    }
}
