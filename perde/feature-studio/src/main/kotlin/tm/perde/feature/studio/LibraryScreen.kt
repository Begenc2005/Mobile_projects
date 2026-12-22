package tm.perde.feature.studio

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import tm.perde.core.midi.library.ItemKind
import tm.perde.core.midi.library.LibraryItem
import tm.perde.core.ui.R as CoreR
import tm.perde.core.ui.components.Pill
import tm.perde.core.ui.components.RailIcon
import tm.perde.core.ui.theme.LocalPerdeColors

@Serializable
data object LibraryRoute

enum class ShareFormat { Midi, Wav }

class LibraryActions(
    val back: () -> Unit = {},
    val open: (LibraryItem) -> Unit = {},
    val import: () -> Unit = {},
    val backUp: () -> Unit = {},
    val restore: () -> Unit = {},
    val rename: (LibraryItem, String) -> Unit = { _, _ -> },
    val delete: (LibraryItem) -> Unit = {},
    val share: (LibraryItem, ShareFormat) -> Unit = { _, _ -> },
    val messageShown: () -> Unit = {},
)

@Composable
fun LibraryScreen(
    onBack: () -> Unit,
    onOpen: (LibraryItem) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val items by viewModel.items.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) viewModel.import(uris)
    }
    val backUpTo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) viewModel.backUp(uri)
    }
    val restoreFrom = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.restore(uri)
    }
    LaunchedEffect(state.toShare) {
        state.toShare?.let { file ->
            share(context, file)
            viewModel.shared()
        }
    }
    LibraryContent(
        items,
        state,
        remember(viewModel, onBack, onOpen) {
            LibraryActions(
                back = onBack,
                open = onOpen,
                // Many file managers do not know the MIDI type, so everything is offered.
                import = { pick.launch(arrayOf("audio/midi", "audio/x-midi", "application/octet-stream", "*/*")) },
                backUp = { backUpTo.launch("Perde ${LocalDate.now()}.zip") },
                restore = { restoreFrom.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                rename = viewModel::rename,
                delete = viewModel::delete,
                share = viewModel::share,
                messageShown = viewModel::messageShown,
            )
        },
    )
}

private fun share(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType(if (file.extension == "wav") "audio/wav" else "audio/midi")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uri)
    try {
        context.startActivity(Intent.createChooser(send, null))
    } catch (_: ActivityNotFoundException) {
        // A device without anything to share to; the file stays in the library.
    }
}

@Composable
internal fun LibraryContent(items: List<LibraryItem>, state: LibraryUiState, actions: LibraryActions) {
    val colors = LocalPerdeColors.current
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val direction = LocalLayoutDirection.current
    var renaming by remember { mutableStateOf<LibraryItem?>(null) }
    var deleting by remember { mutableStateOf<LibraryItem?>(null) }
    Box(Modifier.fillMaxSize().background(colors.lacquer)) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(330.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = insets.calculateStartPadding(direction) + 16.dp,
                end = insets.calculateEndPadding(direction) + 16.dp,
                top = insets.calculateTopPadding() + 4.dp,
                bottom = insets.calculateBottomPadding() + 72.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RailIcon(CoreR.drawable.ic_back, stringResource(R.string.back), actions.back)
                    Text(
                        stringResource(R.string.library_title),
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.padding(start = 6.dp).weight(1f).semantics { heading() },
                    )
                    Pill(
                        stringResource(R.string.import_midi),
                        actions.import,
                        icon = CoreR.drawable.ic_import,
                        strong = true,
                    )
                    Box {
                        var menu by remember { mutableStateOf(false) }
                        RailIcon(CoreR.drawable.ic_more, stringResource(R.string.backup), { menu = true })
                        DropdownMenu(menu, onDismissRequest = { menu = false }, containerColor = colors.panel) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.back_up)) },
                                onClick = {
                                    menu = false
                                    actions.backUp()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.restore)) },
                                onClick = {
                                    menu = false
                                    actions.restore()
                                },
                            )
                        }
                    }
                }
            }
            if (items.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        stringResource(R.string.library_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.textMuted,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 28.dp),
                    )
                }
            }
            items(items, key = { it.id }) { item ->
                ItemRow(item, actions, onRename = { renaming = item }, onDelete = { deleting = item })
            }
        }
        Status(state, actions, Modifier.align(Alignment.BottomCenter).padding(insets).padding(bottom = 12.dp))
    }
    renaming?.let { item ->
        RenameDialog(item, onDone = { title ->
            if (title != null) actions.rename(item, title)
            renaming = null
        })
    }
    deleting?.let { item ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.delete_question, item.title)) },
            text = { Text(stringResource(R.string.delete_warning)) },
            confirmButton = {
                TextButton(onClick = {
                    actions.delete(item)
                    deleting = null
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.keep)) }
            },
        )
    }
}

@Composable
private fun ItemRow(item: LibraryItem, actions: LibraryActions, onRename: () -> Unit, onDelete: () -> Unit) {
    val colors = LocalPerdeColors.current
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.clickable(onClickLabel = stringResource(R.string.open), onClick = { actions.open(item) })) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(start = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(
                    if (item.kind == ItemKind.Recording) CoreR.drawable.ic_record else CoreR.drawable.ic_songs,
                ),
                contentDescription = stringResource(
                    if (item.kind == ItemKind.Recording) R.string.recording else R.string.imported,
                ),
                tint = colors.accent,
                modifier = Modifier.size(22.dp),
            )
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(
                        R.string.item_details,
                        DateUtils.formatElapsedTime(item.durationMs / 1000),
                        item.noteCount,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textMuted,
                )
            }
            Box {
                RailIcon(CoreR.drawable.ic_more, stringResource(R.string.more, item.title), { menu = true })
                DropdownMenu(menu, onDismissRequest = { menu = false }, containerColor = colors.panel) {
                    @Composable
                    fun entry(text: Int, action: () -> Unit) = DropdownMenuItem(
                        text = { Text(stringResource(text)) },
                        onClick = {
                            menu = false
                            action()
                        },
                    )
                    entry(R.string.rename, onRename)
                    entry(R.string.share_wav) { actions.share(item, ShareFormat.Wav) }
                    entry(R.string.share_midi) { actions.share(item, ShareFormat.Midi) }
                    entry(R.string.delete, onDelete)
                }
            }
        }
        HorizontalDivider(color = colors.panelLine.copy(alpha = 0.6f))
    }
}

@Composable
private fun RenameDialog(item: LibraryItem, onDone: (String?) -> Unit) {
    var title by remember { mutableStateOf(item.title) }
    AlertDialog(
        onDismissRequest = { onDone(null) },
        title = { Text(stringResource(R.string.rename)) },
        text = { OutlinedTextField(title, { title = it.take(80) }, singleLine = true) },
        confirmButton = {
            TextButton(onClick = { onDone(title.trim()) }, enabled = title.isNotBlank()) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = { onDone(null) }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Status(state: LibraryUiState, actions: LibraryActions, modifier: Modifier) {
    val colors = LocalPerdeColors.current
    LaunchedEffect(state.message) {
        if (state.message != null) {
            delay(5_000)
            actions.messageShown()
        }
    }
    if (!state.rendering && state.message == null) return
    Row(
        modifier
            .background(colors.panel, MaterialTheme.shapes.medium)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.rendering) {
            CircularProgressIndicator(Modifier.size(20.dp), color = colors.accent, strokeWidth = 2.5.dp)
        }
        Text(
            stringResource(
                when {
                    state.rendering -> R.string.rendering
                    state.message == LibraryMessage.ImportFailed -> R.string.import_failed
                    state.message == LibraryMessage.BackedUp -> R.string.backed_up
                    state.message == LibraryMessage.Restored -> R.string.restored
                    state.message == LibraryMessage.RestoreFailed -> R.string.restore_failed
                    else -> R.string.export_failed
                },
            ),
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}
