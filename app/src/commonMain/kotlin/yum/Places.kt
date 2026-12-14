package yum

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

@Composable
internal fun Places(stock: Stock, vm: InventoryModel) {
    var editing by remember { mutableStateOf<Place?>(null) }
    var home by remember { mutableStateOf(stock.place.home) }
    var place by remember { mutableStateOf("") }
    val nav = vm.nav
    Scroll {
        Header("Где храним", nav::back)
        stock.places
            .groupBy { it.home }
            .forEach { (homeName, places) ->
                Txt(homeName, 18, display = true)
                places.forEach { p ->
                    val count = stock.records.count { it.place == p.id && !it.pending }
                    val current = stock.active == p.id
                    Sheet(color = if (current) Mint else androidx.compose.ui.graphics.Color.White) {
                        Txt(p.name, 17)
                        Txt("${if (current) "Выбрано · " else ""}В списке: $count", 14)
                        Chips {
                            Pill("Открыть", current) {
                                vm.change({ it.copy(active = p.id) }) { nav.home() }
                            }
                            Pill("Переименовать") {
                                editing = p
                                home = p.home
                                place = p.name
                            }
                        }
                    }
                }
            }
        Txt(if (editing == null) "+ Место" else "Переименовать", 18, display = true)
        Entry(home, "Дом, дача…") { home = it }
        Entry(place, "Морозилка, холодильник…") { place = it }
        val valid =
            home.isNotBlank() &&
                place.isNotBlank() &&
                stock.places.none {
                    it.id != editing?.id &&
                        it.home.equals(home.trim(), true) &&
                        it.name.equals(place.trim(), true)
                }
        Action(
            if (editing == null) "Создать место" else "Сохранить",
            Modifier.fillMaxWidth(),
            Ink,
            valid,
        ) {
            val id = editing?.id
            vm.change({ s ->
                if (id == null) s.addPlace(home.trim(), place.trim())
                else
                    s.copy(
                        places =
                            s.places.map {
                                if (it.id == id) it.copy(home = home.trim(), name = place.trim())
                                else it
                            }
                    )
            }) {
                nav.home()
            }
        }
        if (editing != null)
            Pill("Отмена") {
                editing = null
                place = ""
            }
        Txt("У каждого места свои полки и свой разбор", 14, Muted)
        Txt("Память камеры", 18, display = true)
        Action("Запомнить полки · ${stock.place.name}", Modifier.fillMaxWidth(), Lilac) {
            nav.go(Page.Learn(null))
        }
        if (stock.place.scene.isNotEmpty() || stock.items.any { it.last != null }) {
            Action("Забыть раскладку здесь", Modifier.fillMaxWidth()) {
                vm.change({ it.clearShelf() })
            }
        }
        if (stock.views.isNotEmpty())
            Action("Забыть ракурсы всех товаров", Modifier.fillMaxWidth()) {
                vm.change({
                    it.copy(
                        views = emptyMap(),
                        records = it.records.map { row -> row.copy(sample = emptyList()) },
                    )
                })
            }
    }
}
