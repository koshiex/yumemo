package yum

import kotlinx.datetime.*
import kotlinx.serialization.Serializable

@Serializable
enum class Origin {
    Code,
    Label,
    Manual,
    Online,
}

@Serializable
data class Item(
    val id: String,
    val gtin: String,
    val name: String,
    val place: Int,
    val added: LocalDate,
    val anchor: LocalDate,
    val expiry: LocalDate? = null,
    val source: Origin = Origin.Code,
    val brand: String = "",
    val size: String = "",
    val purchased: LocalDate? = null,
    val custom: List<Int>? = null,
    val time: LocalTime? = null,
    val last: Sighting? = null,
    val pending: Boolean = false,
    val sample: List<Int> = emptyList(),
    val suggestions: List<LocalDate> = emptyList(),
    val codeExpiry: LocalDate? = null,
    val online: OnlineDate? = null,
    val reviewed: Boolean = false,
)

// A photo can arrive in the editor as well as in the scan stream. Never discard an explicit choice.
fun Item.proposedExpiry(labels: List<LocalDate>): LocalDate? =
    expiry?.takeIf { date ->
        !pending ||
            reviewed ||
            source == Origin.Manual ||
            source == Origin.Label ||
            labels.all { it == date }
    }

@Serializable
data class Place(
    val id: Int,
    val home: String,
    val name: String,
    val scene: List<Int> = emptyList(),
)

@Serializable
data class Stock(
    val places: List<Place> = listOf(Place(1, "Дом", "Холодильник")),
    val active: Int = 1,
    val records: List<Item> = emptyList(),
    val rules: Rules = Rules(),
    val views: Map<String, List<List<Int>>> = emptyMap(),
    val next: Int = 1,
    // null: ask, empty: local only, otherwise the approved source name.
    val lookupProvider: String? = null,
) {
    val place
        get() = places.first { it.id == active }

    val draft
        get() = records.filter { it.place == active && it.pending }

    val items
        get() = records.filter { it.place == active && !it.pending }

    fun find(id: String) = records.firstOrNull { it.id == id }

    fun addPlace(home: String, name: String): Stock {
        val id = places.maxOf { it.id } + 1
        return copy(places = places + Place(id, home, name), active = id)
    }

    fun updatePlace(change: (Place) -> Place) =
        copy(places = places.map { if (it.id == active) change(it) else it })

    fun scan(
        mark: Mark,
        day: LocalDate,
        sample: List<Int> = emptyList(),
        suggestions: List<LocalDate> = emptyList(),
    ): Stock {
        val existing = find(mark.id)
        if (existing != null) {
            // A sharper still can follow a fast preview frame with the same instance key.
            // Never replace previous suggestions, accepted dates or a different place's draft.
            if (
                !existing.pending ||
                    existing.place != active ||
                    suggestions.isEmpty() ||
                    existing.suggestions.isNotEmpty() ||
                    existing.reviewed ||
                    existing.source == Origin.Manual ||
                    existing.source == Origin.Label
            )
                return this
            if (existing.proposedExpiry(suggestions) != null) return this
            return edit(existing.id) {
                it.copy(expiry = null, suggestions = suggestions.distinct().take(8))
            }
        }
        val known = records.lastOrNull { it.gtin == mark.gtin && !it.name.startsWith("Продукт №") }
        // A label can include production dates. Only a single, uncontradicted GS1 date is trusted.
        val candidates = suggestions.distinct().take(8)
        val trusted = mark.expiry?.takeIf { end -> candidates.all { it == end } }
        val item =
            Item(
                mark.id,
                mark.gtin,
                known?.name ?: "Продукт № $next",
                active,
                day,
                day,
                trusted,
                brand = known?.brand.orEmpty(),
                size = known?.size.orEmpty(),
                pending = true,
                sample = sample,
                suggestions = if (trusted == null) candidates else emptyList(),
                codeExpiry = mark.expiry,
            )
        return copy(records = records + item, next = next + 1)
    }

    fun edit(id: String, change: (Item) -> Item) =
        copy(records = records.map { if (it.id == id) change(it) else it })

    fun discard() = copy(records = records.filterNot { it.place == active && it.pending })

    fun remove(id: String) = copy(records = records.filterNot { it.id == id })

    fun restore(item: Item) = if (find(item.id) == null) copy(records = records + item) else this

    fun commit(day: LocalDate): Stock {
        val result =
            copy(
                records =
                    records.map {
                        if (it.place == active && it.pending)
                            it.copy(
                                added = day,
                                anchor = day,
                                pending = false,
                                sample = emptyList(),
                            )
                        else it
                    }
            )
        return draft.fold(result) { s, i -> s.teach(i.gtin, i.sample) }
    }

    fun teach(gtin: String, patch: List<Int>): Stock {
        if (patch.isEmpty()) return this
        val updated = (views[gtin].orEmpty() + listOf(patch)).distinct().takeLast(8)
        return copy(views = views + (gtin to updated))
    }

    fun clearShelf() =
        updatePlace { it.copy(scene = emptyList()) }
            .copy(records = records.map { if (it.place == active) it.copy(last = null) else it })
}

enum class Group(val title: String) {
    Expired("Срок истёк"),
    Today("Сегодня"),
    Soon("Скоро"),
    Later("Потом"),
    Unknown("Без даты"),
}

fun group(expiry: LocalDate?, today: LocalDate): Group =
    when {
        expiry == null -> Group.Unknown
        expiry < today -> Group.Expired
        expiry == today -> Group.Today
        today.daysUntil(expiry) <= 3 -> Group.Soon
        else -> Group.Later
    }
