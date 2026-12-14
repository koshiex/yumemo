package yum

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.*
import kotlinx.datetime.*

internal const val CHANNEL = "expirations"
internal const val ROUTE = "packages"
private const val DUE = "yumemo.DUE"

// Keep just the next instant armed. Read the current snapshot at delivery, not stale notification
// text.
internal class AndroidPlanner(private val context: Context) {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    @OptIn(kotlin.time.ExperimentalTime::class)
    fun replace(alerts: List<Alert>) {
        val next = alerts.minByOrNull { it.at }?.at
        val intent =
            Intent(context, ReminderReceiver::class.java).setAction(DUE).putExtra("at", next)
        val token =
            PendingIntent.getBroadcast(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        alarms.cancel(token)
        if (next != null) {
            val epoch =
                LocalDateTime.parse(next)
                    .toInstant(TimeZone.currentSystemDefault())
                    .toEpochMilliseconds()
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, epoch, token)
        }
    }

    fun show(alert: Alert) {
        if (
            Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
        )
            return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Сроки годности", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val key = alert.route.hashCode()
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        launch
            .putExtra(ROUTE, alert.route)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val tap =
            PendingIntent.getActivity(
                context,
                key,
                launch,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        manager.notify(
            key,
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle("Yumemo · ${alert.title}")
                .setContentText(alert.body)
                .setAutoCancel(true)
                .setContentIntent(tap)
                .setStyle(Notification.BigTextStyle().bigText(alert.body))
                .build(),
        )
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val planner = AndroidPlanner(context)
                val repo = Repository(PrivateFile(context.noBackupFilesDir.absolutePath))
                repo.load()
                val now = nowHere()
                val start = intent.getStringExtra("at")?.let(LocalDateTime::parse)
                if (
                    intent.action == DUE && start != null && start <= now && start.date == now.date
                ) {
                    val earlier = start.date.minus(1, DateTimeUnit.DAY).atTime(23, 59)
                    repo.stock.value
                        .alerts(earlier)
                        .filter { LocalDateTime.parse(it.at) in start..now }
                        .forEach(planner::show)
                }
                planner.replace(repo.stock.value.alerts(now))
            } finally {
                result.finish()
            }
        }
    }
}
