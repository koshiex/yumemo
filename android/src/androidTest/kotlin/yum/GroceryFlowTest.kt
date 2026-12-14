package yum

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Opt-in, on an empty emulator. Only the system photo chooser is stubbed. */
@RunWith(AndroidJUnit4::class)
class GroceryFlowTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val folder = app.cacheDir.resolve("fixtures")

    private fun locate(text: String): Rect? {
        val root = instrumentation.uiAutomation.rootInActiveWindow ?: return null
        fun search(node: AccessibilityNodeInfo): Rect? {
            if (node.isVisibleToUser && node.text?.contains(text) == true) {
                return Rect().also(node::getBoundsInScreen).takeUnless { it.isEmpty }
            }
            for (index in 0 until node.childCount) {
                val child = node.getChild(index) ?: continue
                search(child)?.let {
                    return it
                }
            }
            return null
        }
        return search(root)
    }

    private fun requireText(text: String): Rect {
        val end = SystemClock.elapsedRealtime() + 8000L
        while (SystemClock.elapsedRealtime() < end) {
            locate(text)?.let {
                return it
            }
            SystemClock.sleep(120)
        }
        error("Missing: $text")
    }

    private fun tap(text: String) {
        device.waitForIdle(1000)
        val rect = requireText(text)
        device.click(rect.centerX(), rect.centerY())
    }

    private fun photo(index: Int) {
        val result = Intent().setData(Uri.fromFile(folder.resolve("$index.jpg")))
        val picker =
            instrumentation.addMonitor(
                IntentFilter(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    addDataType("image/*")
                },
                Instrumentation.ActivityResult(Activity.RESULT_OK, result),
                true,
            )
        try {
            tap("Фото")
            device.waitForIdle(1000)
            check(instrumentation.checkMonitorHit(picker, 1)) { "Image $index did not open" }
        } finally {
            instrumentation.removeMonitor(picker)
        }
    }

    private fun launch() {
        assumeTrue(
            folder.isDirectory &&
                InstrumentationRegistry.getArguments().getString("withPhotos") == "yes"
        )
        startApp()
    }

    private fun startApp() {
        val intent = requireNotNull(app.packageManager.getLaunchIntentForPackage(app.packageName))
        app.startActivity(
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
    }

    private fun scrollTo(text: String) {
        repeat(6) {
            if (locate(text) != null) return
            device.swipe(
                device.displayWidth / 2,
                device.displayHeight * 3 / 4,
                device.displayWidth / 2,
                device.displayHeight / 3,
                20,
            )
            device.waitForIdle(1000)
        }
    }

    /** Only run on an empty emulator with a generated image of the provider's public sample. */
    @Test
    fun publicExampleFromPhoto() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("publicDemo") == "yes")
        val disk = PrivateFile(app.noBackupFilesDir.absolutePath)
        assumeTrue(folder.resolve("42.jpg").exists())
        val before = runBlocking { Repository(disk).also { it.load() }.stock.value }
        assumeTrue(before.records.isEmpty())
        startApp()
        tap("Сканировать покупки")
        if (device.wait(Until.hasObject(By.text("Без сети")), 2000)) tap("Без сети")
        if (device.wait(Until.hasObject(By.text("Искать по коду")), 2000)) tap("Искать по коду")
        check(device.wait(Until.hasObject(By.text("MarkZnak")), 5000))
        check(device.wait(Until.hasObject(By.text("Фото")), 5000))
        photo(42)
        requireText("В пакете: 1")
        requireText("MarkZnak · до")
        tap("Разобрать")
        requireText("1 из 1 со сроком")
        val draft = runBlocking { Repository(disk).also { it.load() }.stock.value.draft.single() }
        check(draft.expiry != null && draft.source == Origin.Online)
        check(!draft.name.startsWith("Продукт №"))
        check(draft.purchased == null)
        tap("Убрать")
        requireText("0 из 0 со сроком")
        device.pressBack()
        check(device.wait(Until.hasObject(By.text("MarkZnak")), 5000))
        tap("MarkZnak")
        tap("Вводить без сети")
        requireText("Без сети")
    }

    @Test
    fun scanFourAndRepeat() {
        launch()
        tap("Сканировать покупки")
        if (device.wait(Until.hasObject(By.text("Вводить без сети")), 3500)) tap("Вводить без сети")
        requireText("Без сети")
        for (i in 0..3) {
            photo(i)
            requireText("В пакете: ${i+1}")
        }
        photo(0)
        requireText("Уже в списке")
        requireText("В пакете: 4")
        tap("Выйти")
        tap("Оставить на потом")
        requireText("Не разобрано: 4")
    }

    @Test
    fun recoverEditInspectAndUndo() {
        launch()
        tap("Не разобрано: 4")
        tap("Ввести дату")
        requireText("Годен до")
        requireText("13 апреля 2027 · с фото")
        val fields = device.findObjects(By.clazz("android.widget.EditText"))
        fields[0].text = "Yumemo Test"
        fields[1].text = "31.02.2027"
        requireText("Проверьте день")
        tap("13 апреля 2027 · с фото")
        requireText("С этикетки")
        tap("Сохранить")
        requireText("1 из 4 со сроком")
        tap("Добавить всё и уточнить позже")
        tap("Не сейчас")
        tap("Осмотреть")
        photo(0)
        tap("✓ Yumemo Test")
        requireText("Та самая")
        tap("Да, здесь")
        requireText("Упаковка")
        scrollTo("Удалить упаковку")
        tap("Удалить упаковку")
        tap("Вернуть")
        requireText("Yumemo Test")
    }

    @Test
    fun twoLabelsWithoutCodesAndPartialOcclusion() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("virtualShelf") == "yes")
        val disk = PrivateFile(app.noBackupFilesDir.absolutePath)
        assumeTrue(disk.read() == null && !folder.exists())
        val patterns =
            listOf(
                intArrayOf(0xd41c32, 0xffcf24, 0x891c33, 0xffdf35),
                intArrayOf(0x1588c7, 0x22f3b1, 0x1833ef, 0x146671),
            )
        val day = LocalDate(2027, 1, 15)
        val left = Item("one", "fake-a", "Молоко", 1, day, day, day)
        val right = Item("two", "fake-b", "Напиток", 1, day, day)
        val initial =
            listOf(left, right).foldIndexed(Stock(records = listOf(left, right))) {
                index,
                stock,
                item ->
                val sample =
                    patches(72, 72) { x, y ->
                        patterns[index][
                            (((x - 16).coerceAtLeast(0) / 10) + ((y - 16).coerceAtLeast(0) / 10)) %
                                4]
                    }
                stock.teach(item.gtin, sample.first.first().colors)
            }
        runBlocking { Repository(disk).update { initial } }
        folder.mkdirs()
        for (step in 0..1) {
            val bitmap = Bitmap.createBitmap(720, 720, Bitmap.Config.ARGB_8888)
            val pixels =
                IntArray(720 * 720) { i ->
                    val x = i % 720 / 10
                    val y = i / 720 / 10
                    val pigment =
                        when {
                            y !in 27..44 -> null
                            x in 9..26 && step == 0 -> patterns.first()
                            x in 45..62 -> patterns.last()
                            else -> null
                        }
                    val rgb =
                        if (pigment == null) 0xeeeeee
                        else pigment[(((x - 9) % 36) * 4 / 18 + (y - 27) * 4 / 18) % 4]
                    rgb or 0xff000000.toInt()
                }
            bitmap.setPixels(pixels, 0, 720, 0, 0, 720, 720)
            folder.resolve("$step.jpg").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            bitmap.recycle()
        }
        startApp()
        tap("Осмотреть")
        photo(0)
        requireText("В кадре: 2")
        requireText("? Молоко")
        requireText("? Напиток")
        photo(1)
        requireText("В кадре: 1")
        requireText("? Напиток")
        check(locate("? Молоко") == null)
        tap("К списку")
        requireText("Молоко")
        val result = runBlocking { Repository(disk).also { it.load() }.stock.value }
        check(result == initial)
    }
}
