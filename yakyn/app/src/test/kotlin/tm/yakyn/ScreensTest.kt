package tm.yakyn

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import tm.yakyn.call.Attendance
import tm.yakyn.call.Attendee
import tm.yakyn.call.CallScreen
import tm.yakyn.call.CallState
import tm.yakyn.call.Phase
import tm.yakyn.data.Appearance
import tm.yakyn.ui.Navigation
import tm.yakyn.ui.Onboarding
import tm.yakyn.ui.Wish
import tm.yakyn.ui.parts.OverlayHost
import tm.yakyn.ui.theme.YakynTheme

/** Walks through the app with sample data and keeps pictures of it in build/screenshots. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "tr-w411dp-h891dp-night-420dpi", application = android.app.Application::class)
class ScreensTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context get() = compose.activity.applicationContext
    private val directory = File(System.getProperty("yakyn.screenshots")!!).apply { mkdirs() }

    private fun show(demo: Demo, content: @Composable () -> Unit) {
        // Many things here move all the time, so the clock only runs when told to.
        compose.mainClock.autoAdvance = false
        val prefs = demo.graph.settings.current
        compose.setContent {
            CompositionLocalProvider(LocalGraph provides demo.graph) {
                YakynTheme(prefs.appearance, prefs.profile?.accent ?: 0, prefs.textScale) { OverlayHost(content) }
            }
        }
        run(1_500)
    }

    /** Lets time pass, on the clock of the animations and for the database behind them. */
    private fun run(millis: Long = 900) {
        repeat((millis / 100).toInt()) {
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(100)
            SystemClock.sleep(1)
            Thread.sleep(12)
        }
    }

    private fun picture(name: String): Bitmap {
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return image
    }

    private fun tap(text: String) {
        compose.onAllNodesWithText(text).onFirst().performClick()
        run()
    }

    private fun press(description: String) {
        compose.onAllNodesWithContentDescription(description).onFirst().performClick()
        run()
    }

    private fun home(name: String, appearance: Appearance) {
        show(Demo(context, appearance = appearance)) { Navigation(null) {} }
        picture("$name-chats")
        press("Etraf")
        picture("$name-near")
        press("Merjen Ataýewa")
        picture("$name-card")
        back()
        press("Aramalar")
        picture("$name-calls")
        press("Profil")
        picture("$name-me")
        press("Sohbetler")
        compose.onNodeWithText("Kerem Yıldız").performTouchInput { longClick() }
        run()
        picture("$name-menu")
    }

    @Test fun homeDark() = home("dark", Appearance.Dark)

    @Test fun homeLight() = home("light", Appearance.Light)

    private fun chat(name: String, appearance: Appearance) {
        val demo = Demo(context, appearance = appearance)
        show(demo) { Navigation(Wish.OpenChat(demo.ids["Aýlar Berdiýewa"]!!)) {} }
        run(1_500)
        picture("$name-chat")
        compose.onNodeWithText("Bu da sunumun son hâli").performTouchInput { longClick() }
        run()
        picture("$name-chat-menu")
        tap("Yanıtla")
        picture("$name-chat-reply")
        press("Vazgeç")
        press("Ekle")
        picture("$name-chat-attach")
        back()
        compose.onAllNodesWithText("şu an burada").onFirst().performClick()
        run(1_500)
        picture("$name-person")
    }

    @Test fun chatDark() = chat("dark", Appearance.Dark)

    @Test fun chatLight() = chat("light", Appearance.Light)

    /** A finger stays on a chat: the light spreads under it, and leaves with the finger. */
    private fun touch(name: String, appearance: Appearance) {
        show(Demo(context, appearance = appearance)) { Navigation(null) {} }
        compose.onNodeWithText("Kerem Yıldız").performTouchInput { down(center) }
        run(300)
        val pressed = picture("$name-touch")
        compose.onNodeWithText("Kerem Yıldız").performTouchInput { cancel() }
        run(700)
        assertFalse("nothing is seen under the finger", pressed.sameAs(picture("$name-touch-over")))
    }

    @Test fun touchDark() = touch("dark", Appearance.Dark)

    @Test fun touchLight() = touch("light", Appearance.Light)

    private fun back() {
        compose.activity.onBackPressedDispatcher.onBackPressed()
        run()
    }

    @Test fun backClosesWhatIsOpenAndThenTheChat() {
        val demo = Demo(context)
        show(demo) { Navigation(Wish.OpenChat(demo.ids["Aýlar Berdiýewa"]!!)) {} }
        press("Ekle")
        compose.onNodeWithText("Fotoğraf çek").assertExists()
        back()
        compose.onNodeWithText("Fotoğraf çek").assertDoesNotExist()
        compose.onNodeWithText("şu an burada").assertExists()
        back()
        compose.onNodeWithText("şu an burada").assertDoesNotExist()
        compose.onNodeWithText("Sohbetler").assertExists()
    }

    /** Somebody comes and goes: the light has to go out as well as on. */
    @Test fun lightsGoOnAndOff() {
        val demo = Demo(context)
        show(demo) { Navigation(null) {} }
        val everybody = demo.present.value
        repeat(3) {
            demo.present.value = emptyMap()
            run(1_200)
            demo.present.value = everybody
            run(1_200)
        }
        compose.onNodeWithText("Sohbetler").assertExists()
    }

    @Test fun group() {
        val demo = Demo(context)
        show(demo) { Navigation(Wish.OpenChat(demo.group)) {} }
        run(1_500)
        picture("dark-group-chat")
        compose.onAllNodesWithText("Ofis çay ekibi").onFirst().performClick()
        run(1_500)
        picture("dark-group")
    }

    @Test fun settings() {
        val demo = Demo(context)
        show(demo) { Navigation(null) {} }
        press("Profil")
        for ((name, title) in listOf("privacy" to "Gizlilik", "appearance" to "Görünüm", "notifications" to "Bildirimler", "network" to "Ağ", "about" to "Yakyn hakkında")) {
            // Out from below the floating navigation.
            compose.onRoot().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.2f) }
            run()
            tap(title)
            picture("dark-settings-$name")
            press("Geri")
        }
        compose.onRoot().performTouchInput { swipeDown(startY = height * 0.2f, endY = height * 0.8f) }
        run()
        tap("Düzenle")
        picture("dark-edit-profile")
        press("Geri")
        press("Sohbetler")
        press("Yeni sohbet")
        picture("dark-new-chat")
        tap("Yeni grup")
        tap("Aýlar Berdiýewa")
        tap("Döwlet")
        picture("dark-new-group")
    }

    @Test fun beginning() {
        show(Demo(context, populated = false)) { Onboarding() }
        run(2_500)
        picture("start-hello")
        tap("Başlayalım")
        picture("start-who")
    }

    @Test fun emptyLight() {
        val demo = Demo(context, appearance = Appearance.Light)
        demo.graph.database.clearAllTables()
        demo.present.value = emptyMap()
        show(demo) { Navigation(null) {} }
        picture("empty-chats")
        press("Etraf")
        picture("empty-near")
    }

    private fun call(name: String, state: (Demo, List<Attendee>) -> CallState, levels: (List<Attendee>) -> Map<String, Float> = { emptyMap() }) {
        val demo = Demo(context)
        val people = listOf("Aýlar Berdiýewa" to 1, "Kerem Yıldız" to 2, "Döwlet" to 5, "Merjen Ataýewa" to 4).map { (person, accent) ->
            Attendee(demo.ids[person]!!, person, demo.present.value[demo.ids[person]!!]!!.profile.avatar, accent, Attendance.Connected, microphone = accent != 5)
        }
        demo.graph.calls.pretend(state(demo, people), levels(people))
        show(demo) { CallScreen(false, {}, {}, {}) }
        picture(name)
    }

    private fun state(demo: Demo, person: Attendee, phase: Phase, video: Boolean = false, incoming: Boolean = false) = CallState(
        "x", person.id, false, person.name, person.picture, person.accent, video, incoming, person.id, phase, listOf(person),
        0, connectedAt = if (phase == Phase.Talking) SystemClock.elapsedRealtime() - 83_000 else 0,
    )

    @Test fun callIncoming() = call("call-incoming", { demo, people -> state(demo, people[0], Phase.Ringing, video = true, incoming = true) })

    @Test fun callVoice() = call("call-voice", { demo, people -> state(demo, people[0], Phase.Talking) }, { mapOf(it[0].id to 0.35f) })

    @Test fun callGroup() = call(
        "call-group",
        { demo, people -> state(demo, people[0], Phase.Talking).copy(isGroup = true, title = "Ofis çay ekibi", picture = null, people = people) },
        { mapOf(it[1].id to 0.3f) },
    )

    @Test fun callGroupWithOneLeft() {
        call("call-group-one-left", { demo, people ->
            state(demo, people[0], Phase.Talking).copy(
                isGroup = true, title = "Ofis çay ekibi", picture = null,
                people = people.mapIndexed { i, person -> if (i == 1) person else person.copy(attendance = Attendance.Gone) },
            )
        })
        compose.onNodeWithText("1 kişi: Kerem").assertExists()
    }
}
