package yum

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.remember

open class YumemoActivity : ComponentActivity(), SystemBridge {
    private val request = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    private var route: String? = null
    private val planner by lazy { AndroidPlanner(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) route = intent.getStringExtra(ROUTE)
        setContent {
            App(noBackupFilesDir.absolutePath, this, remember { AndroidLens(this) }) {
                active,
                action ->
                BackHandler(enabled = active, onBack = action)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        route = intent.getStringExtra(ROUTE)
    }

    override fun consumeRoute() = route.also { route = null }

    override fun notificationsAllowed() =
        getSystemService(NotificationManager::class.java).let { manager ->
            manager.areNotificationsEnabled() &&
                manager.getNotificationChannel(CHANNEL)?.importance !=
                    NotificationManager.IMPORTANCE_NONE
        }

    override fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33) request.launch(Manifest.permission.POST_NOTIFICATIONS)
        else settings()
    }

    override fun settings() {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
        )
    }

    override fun schedule(alerts: List<Alert>) = planner.replace(alerts)
}
