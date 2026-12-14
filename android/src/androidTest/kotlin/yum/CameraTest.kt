package yum

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.*
import org.junit.runner.RunWith

/** Runs on a fresh, camera-enabled emulator without relying on a camera app or sample fixtures. */
@RunWith(AndroidJUnit4::class)
class CameraTest {
    @Test
    fun captureAndReturn() {
        val run = InstrumentationRegistry.getInstrumentation()
        val app = run.targetContext
        Assume.assumeTrue(
            app.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
        val device = UiDevice.getInstance(run)
        fun button(text: String) =
            requireNotNull(device.wait(Until.findObject(By.text(text)), 20000)) { text }
        app.startActivity(
            requireNotNull(app.packageManager.getLaunchIntentForPackage(app.packageName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        button("Сканировать покупки").click()
        if (device.wait(Until.hasObject(By.text("Вводить без сети")), 3500)) {
            button("Вводить без сети").click()
        }
        button("Без сети").click()
        button("Искать по коду").click()
        button("MarkZnak").click()
        button("Вводить без сети").click()
        button("Снять").click()
        button("К камере").click()
        Assert.assertTrue(button("Снять").isEnabled)
        button("Выйти").click()
        Assert.assertTrue(button("Сканировать покупки").isEnabled)
    }
}
