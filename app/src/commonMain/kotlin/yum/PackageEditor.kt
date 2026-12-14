package yum

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
internal fun PackageEditor(item: Item, page: Page.Edit, vm: InventoryModel, lens: Lens) {
    // Follow a late lookup only until each field has been touched.
    val lookups by vm.lookups.collectAsStateWithLifecycle()
    var editedName by remember { mutableStateOf<String?>(null) }
    var editedBrand by remember { mutableStateOf<String?>(null) }
    val name = editedName ?: item.name
    val brand = editedBrand ?: item.brand
    var size by remember { mutableStateOf(item.size) }
    var purchase by remember { mutableStateOf(item.purchased.field()) }
    var editedDate by remember { mutableStateOf<String?>(null) }
    var editedSource by remember { mutableStateOf<Origin?>(null) }
    var candidates by remember { mutableStateOf(item.suggestions) }
    val date = editedDate ?: item.proposedExpiry(candidates).field()
    val source = editedSource ?: item.source
    var camera by remember {
        mutableStateOf(page.camera && item.suggestions.isEmpty() && !item.hasDateConflict)
    }
    var frozen by remember { mutableStateOf(false) }
    val buy = parseDate(purchase)
    val end = parseDate(date)
    val valid =
        (date.isBlank() || end != null) && (purchase.isBlank() || buy != null) && name.isNotBlank()
    val nav = vm.nav
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            Scroll {
                Header("Данные упаковки", nav::back)
                lookups[item.id]?.let { Txt(it.caption(), 14, Muted) }
                Txt("Название")
                Entry(name, "Как называется продукт?") { editedName = it }
                Txt("Годен до · ДД.ММ.ГГГГ")
                Entry(date, "Например, 16.01.2027") {
                    editedDate = it
                    editedSource = Origin.Manual
                }
                if (date.isNotEmpty() && end == null) Txt("Проверьте день, месяц и год", 14)
                if (end != null) {
                    Txt(item.copy(expiry = end, source = source).origin(), 14, Muted)
                    if (end < vm.now.date)
                        Sheet(color = Tomato) { Txt("Срок уже истёк. Сверьте год на упаковке.") }
                    if (buy != null && buy > end)
                        Sheet(color = Lemon) {
                            Txt("Дата покупки позже срока. Проверьте обе даты.")
                        }
                }
                if (!camera)
                    Action("Считать дату с этикетки", Modifier.fillMaxWidth(), Lemon) {
                        camera = true
                    }
                else {
                    Txt("Покажите надпись «Годен до». Не выбирайте дату производства.", 14)
                    lens.Preview(
                        Mode.Label,
                        false,
                        frozen,
                        Modifier.fillMaxWidth().height(260.dp),
                    ) { shot ->
                        if (!frozen) {
                            val found = shot.dates
                            if (found.isNotEmpty()) {
                                candidates = (found + candidates).distinct().take(8)
                                frozen = true
                            }
                        }
                    }
                    Pill("Ввести вручную") {
                        camera = false
                        frozen = false
                    }
                }
                if ((candidates.isNotEmpty() || item.hasDateConflict) && (!camera || frozen)) {
                    Sheet {
                        Txt("Какая дата после «Годен до»?")
                        Txt("Сверьте с упаковкой. Дата изготовления — не срок годности.", 14, Muted)
                        if (
                            (candidates + listOfNotNull(item.codeExpiry, item.online?.date))
                                .distinct()
                                .size > 1
                        )
                            Txt("Источники расходятся")
                        item.online?.let { evidence ->
                            Pill("${evidence.date.printed()} · ${evidence.provider}") {
                                editedDate = evidence.date.field()
                                editedSource = Origin.Online
                                camera = false
                                frozen = false
                            }
                        }
                        item.codeExpiry?.let { code ->
                            Pill("${code.printed()} · по маркировке") {
                                editedDate = code.field()
                                editedSource = Origin.Code
                                camera = false
                                frozen = false
                            }
                        }
                        candidates.forEach { proposal ->
                            Action(
                                "${proposal.printed()} · с фото",
                                Modifier.fillMaxWidth(),
                                if (end == proposal) Mint
                                else androidx.compose.ui.graphics.Color.White,
                            ) {
                                editedDate = proposal.field()
                                editedSource = Origin.Label
                                camera = false
                                frozen = false
                            }
                        }
                        if (camera) Pill("Считать ещё раз") { frozen = false }
                    }
                }
                Txt("Дополнительно", 18, display = true)
                Entry(brand, "Бренд") { editedBrand = it }
                Entry(size, "Объём или масса") { size = it }
                Entry(purchase, "Куплено · ДД.ММ.ГГГГ") { purchase = it }
                if (purchase.isNotEmpty() && buy == null) Txt("Проверьте дату покупки", 14)
                Action("Позже", Modifier.fillMaxWidth()) {
                    nav.back()
                    page.remaining.firstOrNull()?.let {
                        nav.go(Page.Edit(it, page.remaining.drop(1), true))
                    }
                }
            }
        }
        Bottom {
            Action(
                if (end == null) "Оставить без даты" else "Сохранить",
                Modifier.fillMaxWidth(),
                Ink,
                valid,
            ) {
                val updated =
                    item.copy(
                        name = name.trim(),
                        brand = brand.trim(),
                        size = size.trim(),
                        purchased = buy,
                        expiry = end,
                        source = source,
                        suggestions = if (end == null) candidates else emptyList(),
                    )
                vm.save(updated, page)
            }
        }
    }
}

private val Item.hasDateConflict: Boolean
    get() = codeExpiry != null && online != null && codeExpiry != online?.date
