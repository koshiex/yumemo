package yum

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/** A direct package lookup. The provider's public name also scopes the user's consent. */
interface ProductSource : AutoCloseable {
    val name: String

    suspend fun lookup(code: String): LookupResult

    override fun close() {}
}

sealed interface LookupResult {
    data class Found(val name: String?, val brand: String?, val expiry: LocalDate?) : LookupResult

    data object NotFound : LookupResult

    data object Offline : LookupResult

    data object Unavailable : LookupResult
}

/** Transient UI state. The identity of Loading distinguishes two scans across a discard. */
sealed interface LookupState {
    class Loading internal constructor() : LookupState

    data object NotFound : LookupState

    data object NoExpiry : LookupState

    data object Offline : LookupState

    data object Unavailable : LookupState
}

@Serializable data class OnlineDate(val provider: String, val date: LocalDate)

internal fun Item.enrichedBy(provider: String, result: LookupResult.Found): Item {
    val remote = result.expiry?.let { OnlineDate(provider, it) }
    val conflict =
        remote != null &&
            ((codeExpiry != null && codeExpiry != remote.date) ||
                suggestions.any { it != remote.date })
    val accepted = !conflict && remote != null
    return copy(
        name = if (name.startsWith("Продукт №")) result.name ?: name else name,
        brand = brand.ifBlank { result.brand.orEmpty() },
        online = remote,
        expiry = if (conflict) null else expiry ?: remote?.date,
        source = if (accepted && codeExpiry == null) Origin.Online else source,
        suggestions = if (accepted) emptyList() else suggestions,
    )
}
