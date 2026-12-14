package yum

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

@Composable
internal fun Detail(item: Item, stock: Stock, vm: InventoryModel) {
    val nav = vm.nav
    val day = vm.now.date
    val next = item.times(stock.rules, vm.now).firstOrNull()
    Scroll {
        Header("Упаковка", nav::back)
        Sheet(color = group(item.expiry, day).tone) {
            Txt(item.status(day), 17, display = true)
            item.expiry?.let { Txt(it.printed(), 21, display = true) }
            Txt(item.origin(), 14)
        }
        Txt(item.label(stock), 21, display = true)
        if (item.brand.isNotBlank() || item.size.isNotBlank())
            Txt(listOf(item.brand, item.size).filter(String::isNotBlank).joinToString(" · "))
        Action(if (item.expiry == null) "Уточнить срок" else "Изменить", Modifier.fillMaxWidth()) {
            nav.go(Page.Edit(item.id))
        }
        stock.items
            .filter { it.id != item.id && it.gtin == item.gtin }
            .forEach { other ->
                Pill("Такое же · ${other.label(stock)} · ${other.status(day)}") {
                    nav.go(Page.Detail(other.id))
                }
            }
        Action("Найти на полке", Modifier.fillMaxWidth(), Lilac) { nav.go(Page.Inspect(item.id)) }
        Sheet {
            item.last?.let { Txt("${it.zone} · ${it.at.friendly()}") }
                ?: Txt("Место на полке ещё не запомнили", 14, Muted)
            Txt("Добавлено · ${item.added.printed()}")
            item.purchased?.let { Txt("Куплено · ${it.printed()}") }
            Txt(
                when {
                    item.expiry == null -> "Нет даты для напоминания"
                    !stock.rules.enabled -> "Напоминания выключены"
                    !vm.allowed -> "Нет разрешения телефона"
                    item.custom?.isEmpty() == true -> "Не напоминать об этой упаковке"
                    next == null -> "Будущих напоминаний нет"
                    else -> "Напомним · ${next.friendly()}"
                },
                14,
            )
            Pill("Напоминания") { nav.go(Page.Notifications(item.id)) }
        }
        Txt("Как выглядит на полке", 17, display = true)
        stock.views[item.gtin].orEmpty().forEachIndexed { i, sample ->
            Pill("Удалить ракурс ${i+1}") {
                vm.change({ s ->
                    s.copy(
                        views =
                            s.views +
                                (item.gtin to
                                    s.views[item.gtin].orEmpty().filterNot { it == sample })
                    )
                })
            }
        }
        Action("+ Ракурс", Modifier.fillMaxWidth()) { nav.go(Page.Learn(item.id)) }
        Action("Удалить упаковку", Modifier.fillMaxWidth(), Tomato) { vm.remove(item) }
    }
}
