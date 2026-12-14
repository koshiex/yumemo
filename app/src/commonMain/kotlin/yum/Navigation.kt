package yum

import androidx.compose.runtime.*

internal sealed interface Page {
    data object Home : Page

    data object Places : Page

    data object Scan : Page

    data object Review : Page

    data class Detail(val id: String) : Page

    data class Edit(
        val id: String,
        val remaining: List<String> = emptyList(),
        val camera: Boolean = false,
    ) : Page

    data class Inspect(val target: String? = null) : Page

    data class Learn(val id: String?) : Page

    data class Notifications(val id: String? = null) : Page
}

internal class Navigation {
    private val past = mutableStateListOf<Page>(Page.Home)
    val page
        get() = past.last()

    var exitDraft by mutableStateOf(false)
    var undo by mutableStateOf<Item?>(null)
    var focusIds by mutableStateOf<Set<String>>(emptySet())

    fun go(next: Page) {
        undo = null
        if (page != next) past.add(next)
    }

    fun back() {
        if (past.size > 1) past.removeAt(past.lastIndex)
    }

    fun home() {
        exitDraft = false
        focusIds = emptySet()
        while (past.size > 1) back()
    }

    fun requestBack(stock: Stock) {
        if (
            stock.draft.isNotEmpty() && (page == Page.Scan || page == Page.Review && past.size == 2)
        )
            exitDraft = true
        else back()
    }
}
