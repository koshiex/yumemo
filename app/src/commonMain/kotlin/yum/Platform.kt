package yum

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlinx.datetime.*

internal enum class Mode {
    Scan,
    Label,
    Inspect,
    Learn,
}

internal data class Shot(
    val frame: Frame = Frame(),
    val marks: List<Pair<Mark, Seen>> = emptyList(),
) {
    val candidate
        get() = marks.minByOrNull { (_, p) ->
            (p.x - .5f) * (p.x - .5f) + (p.y - .5f) * (p.y - .5f)
        }

    val dates
        get() = datesIn(frame.words.joinToString(" ") { it.text })

    val suggestions
        get() = if (marks.size == 1) dates else emptyList()

    val sample
        get() = frame.patches.firstOrNull()?.colors.orEmpty()
}

internal interface Lens {
    @Composable
    fun Preview(
        mode: Mode,
        torch: Boolean,
        frozen: Boolean,
        modifier: Modifier,
        onShot: (Shot) -> Unit,
    )
}

class Alert(val at: String, val title: String, val body: String, val route: String)

interface SystemBridge {
    fun notificationsAllowed(): Boolean

    fun requestNotifications()

    fun settings()

    fun schedule(alerts: List<Alert>)

    fun consumeRoute(): String?
}

@OptIn(kotlin.time.ExperimentalTime::class)
internal fun nowHere() =
    kotlin.time.Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())

internal fun Stock.alerts(now: LocalDateTime) =
    notices(now).map {
        Alert(it.at.toString(), it.title, it.body, it.ids.joinToString(","))
    }
