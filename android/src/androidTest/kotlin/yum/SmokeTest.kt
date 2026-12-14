package yum

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SmokeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)

    private fun button(text: String) =
        requireNotNull(device.wait(Until.findObject(By.text(text)), 7000)) { text }

    @Test
    fun coldStartAndPlaces() {
        val context = instrumentation.targetContext
        val intent =
            requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        context.startActivity(
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        button("Холодильник").click()
        assertTrue(button("Где храним").isEnabled)
        device.pressBack()
        assertTrue(button("Холодильник").isEnabled)
    }
}
