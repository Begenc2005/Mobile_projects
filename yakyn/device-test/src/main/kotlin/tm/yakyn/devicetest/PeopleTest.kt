package tm.yakyn.devicetest

import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.File
import java.util.regex.Pattern
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * Several people on one phone: Ana uses the app, Bek and Jan copies of it. They find each other over
 * the real network of the device, write, call and block each other, with nothing but their fingers.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class PeopleTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)

    @Before
    fun neverIdle() {
        // Lights glow and waves run, so the screen hardly ever stands still.
        Configurator.getInstance().waitForIdleTimeout = 0
        Configurator.getInstance().waitForSelectorTimeout = 0
    }

    private fun shell(command: String) = device.executeShellCommand(command)

    private fun open(app: String, fresh: Boolean = false) {
        val context = instrumentation.targetContext
        val intent = checkNotNull(context.packageManager.getLaunchIntentForPackage(app)) { "$app is not installed" }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (fresh) shell("pm clear $app")
        if (fresh) for (permission in listOf("RECORD_AUDIO", "CAMERA", "POST_NOTIFICATIONS")) shell("pm grant $app android.permission.$permission")
        shell("cmd statusbar collapse")
        context.startActivity(intent)
        assertTrue("$app does not open", device.wait(Until.hasObject(By.pkg(app).depth(0)), 30_000))
        SystemClock.sleep(700)
    }

    private fun picture(name: String) {
        val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "screenshots").apply { mkdirs() }
        instrumentation.uiAutomation.takeScreenshot()?.let { shot ->
            File(directory, "$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** What was on the screen when something was missing. */
    private fun evidence() {
        val name = "missing-${System.currentTimeMillis()}"
        picture(name)
        runCatching { device.dumpWindowHierarchy(File(instrumentation.targetContext.getExternalFilesDir(null), "screenshots/$name.xml")) }
    }

    private fun find(what: BySelector, seconds: Int = 20): UiObject2 {
        val found = device.wait(Until.findObject(what), seconds * 1000L)
        if (found == null) evidence()
        assertNotNull("not on the screen: $what", found)
        return found
    }

    private fun tap(what: BySelector, seconds: Int = 20) {
        // Something that is just moving can be gone by the time it is touched.
        repeat(4) {
            try {
                find(what, seconds).click()
                SystemClock.sleep(600)
                return
            } catch (_: StaleObjectException) {
                SystemClock.sleep(300)
            }
        }
        find(what, seconds).click()
    }

    /** Types into the first field, which may still be sliding in. */
    private fun fill(text: String) {
        repeat(6) {
            try {
                find(FIELD).text = text
                SystemClock.sleep(400)
                if (device.hasObject(By.copy(FIELD).text(text))) return
            } catch (_: StaleObjectException) {
                SystemClock.sleep(300)
            }
        }
        evidence()
        throw AssertionError("cannot type: $text")
    }

    private fun gone(what: BySelector, seconds: Int = 30) {
        val left = device.wait(Until.gone(what), seconds * 1000L)
        if (!left) evidence()
        assertTrue("still on the screen: $what", left)
    }

    private fun meet(app: String, name: String) {
        open(app, fresh = true)
        tap(By.text("Get started"), 40)
        fill(name)
        tap(By.text("Continue"))
        tap(By.text("Start"))
        find(By.desc("Around you"))
    }

    @Test
    fun a_theyFindEachOther() {
        meet(ANA, "Ana")
        meet(BEK, "Bek")
        tap(By.desc("Around you"))
        find(By.text("Ana"), 40)
        SystemClock.sleep(1_500)
        picture("1-bek-sees-ana")
        open(ANA)
        tap(By.desc("Around you"))
        find(By.text("Bek"), 40)
        picture("2-ana-sees-bek")
    }

    private fun write(text: String) {
        fill(text)
        tap(By.desc("Send"))
        find(By.text(text))
    }

    @Test
    fun b_theyWriteToEachOther() {
        open(ANA)
        tap(By.desc("Chats"))
        // The strip of people who are around.
        tap(By.text("Bek"))
        write("Hello from Ana")
        find(By.desc("Delivered"), 15)
        open(BEK)
        tap(By.desc("Chats"))
        find(By.text("Hello from Ana"), 20)
        picture("3-bek-has-a-message")
        tap(By.text("Hello from Ana"))
        write("Hello Ana!")
        picture("4-bek-answers")
        open(ANA)
        find(By.text("Hello Ana!"), 20)
        find(By.desc("Read"), 20)
        picture("5-the-chat")
        shell("settings put secure show_ime_with_hard_keyboard 1")
        find(FIELD).click()
        SystemClock.sleep(2_500)
        picture("5b-the-keyboard")
        shell("settings put secure show_ime_with_hard_keyboard 0")
        device.pressBack()
    }

    @Test
    fun c_theyTalk() {
        open(ANA)
        openChatWith("Bek")
        tap(By.desc("Voice call"))
        find(By.desc("Hang up"), 25)
        picture("6-ana-calls")
        // Bek's phone rings: a notification with an answer button on top of everything.
        // The system wraps the word in invisible characters.
        val answer = Pattern.compile("(?is).*answer.*")
        if (device.wait(Until.findObject(By.text(answer)), 12_000) == null) {
            device.openNotification()
            find(By.text(answer), 12)
        }
        picture("7-bek-is-called")
        tap(By.text(answer))
        find(By.pkg(BEK).desc("Hang up"), 25)
        find(By.pkg(BEK).text(CLOCK), 40)
        SystemClock.sleep(2_000)
        picture("8-they-talk")
        tap(By.pkg(BEK).desc("Turn camera on"))
        SystemClock.sleep(4_000)
        picture("9-bek-films")
        open(ANA)
        tap(By.text("Back to the call"))
        SystemClock.sleep(4_000)
        picture("10-ana-sees-the-film")
        hangUp()
        SystemClock.sleep(3_000)
        open(ANA)
        // The call has left its trace in the chat.
        find(By.pkg(ANA).text("Voice call"))
        picture("10b-the-call-in-the-chat")
    }

    /** While one is watching, the buttons hide after a moment and come back at a touch. */
    private fun hangUp(app: String = ANA) {
        val button = By.pkg(app).desc("Hang up")
        repeat(8) {
            val shown = device.findObject(button)
            if (shown == null) device.click(device.displayWidth / 2, device.displayHeight / 2) else runCatching { shown.click() }
            SystemClock.sleep(900)
            if (shown != null && device.wait(Until.gone(By.pkg(app).desc("Minimise")), 4_000) && device.findObject(button) == null) return
        }
        evidence()
        throw AssertionError("the call does not end")
    }

    @Test
    fun d_whoIsBlockedSeesNothing() {
        open(ANA)
        openChatWith("Bek")
        tap(By.text("here now"))
        val block = By.text("Block")
        repeat(6) { if (!device.hasObject(block)) device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 4, 20) }
        tap(block)
        find(By.text("Block Bek?"))
        SystemClock.sleep(500)
        picture("11-blocking")
        device.findObjects(block).maxBy { it.visibleCenter.x }.click()
        SystemClock.sleep(1_000)
        open(BEK)
        home()
        tap(By.desc("Around you"))
        gone(By.text("Ana"), 25)
        find(By.text("Quiet around here"))
        SystemClock.sleep(8_000)
        assertTrue("Ana came back", !device.hasObject(By.text("Ana")))
        picture("12-bek-sees-nobody")
        open(ANA)
        repeat(3) { if (!device.hasObject(By.text("Unblock"))) device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 4, 20) }
        tap(By.text("Unblock"))
        open(BEK)
        find(By.text("Ana"), 40)
        picture("13-bek-sees-ana-again")
    }

    /** Takes the call that is ringing for [app], from its notification. */
    private fun answer(app: String) {
        val answer = Pattern.compile("(?is).*answer.*")
        if (device.wait(Until.findObject(By.text(answer)), 6_000) == null) device.openNotification()
        tap(By.text(answer))
        shell("cmd statusbar collapse")
        find(By.desc("Hang up"), 25)
        Log.i("YakynTest", "$app has answered")
    }

    @Test
    fun e_aGroupTalks() {
        meet(JAN, "Jan")
        tap(By.desc("Around you"))
        find(By.text("Ana"), 40)
        open(ANA)
        home()
        tap(By.desc("Chats"))
        // Both have to be here before they can be asked.
        find(By.text("Jan"), 40)
        tap(By.desc("New chat"))
        tap(By.text("New group"))
        fill("Team")
        tap(By.text("Bek"))
        tap(By.text("Jan"))
        picture("14-a-new-group")
        tap(By.text("Create group of 3"))
        write("Hello team")
        find(By.desc("Delivered"), 20)
        open(BEK)
        home()
        tap(By.desc("Chats"))
        find(By.text("Ana: Hello team"), 20)
        open(ANA)
        tap(By.desc("Voice call"))
        find(By.pkg(ANA).desc("Hang up"), 25)
        answer("one of them")
        answer("the other one")
        open(ANA)
        tap(By.text("Back to the call"))
        // A tile only carries a name once the voices are connected.
        find(By.pkg(ANA).text("Bek"), 30)
        find(By.pkg(ANA).text("Jan"), 30)
        SystemClock.sleep(1_500)
        picture("15-three-people-talk")
        hangUp(ANA)
        SystemClock.sleep(2_000)
        open(BEK)
        tap(By.text("Back to the call"))
        find(By.pkg(BEK).text("1 person: Jan"))
        // The system takes its time to colour the status bar.
        SystemClock.sleep(4_000)
        picture("16-two-stay")
        hangUp(BEK)
        open(JAN)
        gone(By.text("Back to the call"), 20)
        picture("17-everybody-is-home")
    }

    /** Back to the first screen of the app, wherever it was. */
    private fun home() {
        repeat(5) {
            if (device.hasObject(By.desc("Around you"))) return
            device.pressBack()
            SystemClock.sleep(900)
        }
    }

    private fun openChatWith(name: String) {
        home()
        tap(By.desc("Chats"))
        tap(By.text(name))
        find(FIELD)
        Log.i("YakynTest", "chat with $name is open")
    }

    private companion object {
        const val ANA = "tm.yakyn"
        const val BEK = "tm.yakyn.twin"
        const val JAN = "tm.yakyn.third"

        /** The first text field on the screen: one's name in the beginning, the message in a chat. */
        val FIELD: BySelector = By.clazz("android.widget.EditText")
        val CLOCK: Pattern = Pattern.compile("\\d+:\\d\\d")
    }
}
