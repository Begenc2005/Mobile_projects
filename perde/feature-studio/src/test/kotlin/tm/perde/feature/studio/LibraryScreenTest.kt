package tm.perde.feature.studio

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import tm.perde.core.midi.library.ItemKind
import tm.perde.core.midi.library.LibraryItem
import tm.perde.core.ui.theme.PerdeTheme

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "tr-rTR-w891dp-h411dp-xhdpi")
class LibraryScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val items = listOf(
        LibraryItem(1, ItemKind.Recording, "22 Ara 18:05", "a.mid", 0, 74_000, 312),
        LibraryItem(2, ItemKind.Import, "Nocturne op. 9", "b.mid", 0, 268_000, 1_904),
    )
    private val log = mutableListOf<String>()

    private fun show(items: List<LibraryItem>, state: LibraryUiState = LibraryUiState()) = compose.setContent {
        PerdeTheme {
            LibraryContent(
                items, state,
                LibraryActions(
                    open = { log += "open ${it.id}" },
                    backUp = { log += "back up" },
                    restore = { log += "restore" },
                    delete = { log += "delete ${it.id}" },
                    share = { item, format -> log += "$format ${item.id}" },
                ),
            )
        }
    }

    @Test
    fun opensSharesAndAsksBeforeDeleting() {
        show(items)
        compose.onNodeWithText("Nocturne op. 9").performClick()
        compose.onNodeWithContentDescription("22 Ara 18:05 için seçenekler").performClick()
        compose.onNodeWithText("Ses olarak paylaş (WAV)").performClick()
        compose.onNodeWithContentDescription("22 Ara 18:05 için seçenekler").performClick()
        compose.onNodeWithText("Sil").performClick()
        assertEquals(listOf("open 2", "Wav 1"), log)
        compose.onNodeWithText("Sil").performClick()
        assertEquals("delete 1", log.last())
    }

    @Test
    fun backsUpAndRestores() {
        show(items, LibraryUiState(message = LibraryMessage.Restored))
        compose.onNodeWithText("Yedekteki her şey geri geldi").assertExists()
        compose.onNodeWithContentDescription("Yedekle veya geri yükle").performClick()
        compose.onNodeWithText("Her şeyi dosyaya yedekle").performClick()
        compose.onNodeWithContentDescription("Yedekle veya geri yükle").performClick()
        compose.onNodeWithText("Yedekten geri yükle").performClick()
        assertEquals(listOf("back up", "restore"), log)
    }

    @Test
    fun explainsItselfWhenEmpty() {
        show(emptyList())
        compose.onNodeWithText("Kayıtların burada", substring = true).assertExists()
        assertTrue(log.isEmpty())
    }

    @Test
    fun showsThatAnExportIsRunning() {
        show(items, LibraryUiState(rendering = true))
        compose.onNodeWithText("Dosya hazırlanıyor…").assertExists()
        val directory = File(System.getProperty("perde.screenshots")!!).apply { mkdirs() }
        // The spinner never rests, so the picture is taken between two frames.
        File(directory, "library.png").outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
