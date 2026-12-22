package tm.perde.feature.piano

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import tm.perde.core.audio.AudioState
import tm.perde.core.audio.Pedal
import tm.perde.core.audio.SoundSettings
import tm.perde.core.midi.NoteNaming
import tm.perde.core.midi.NoteSink
import tm.perde.core.midi.octaveOf
import tm.perde.core.midi.pitchName
import tm.perde.core.ui.R as CoreR
import tm.perde.core.ui.components.CompactSlider
import tm.perde.core.ui.components.Pill
import tm.perde.core.ui.components.RailIcon
import tm.perde.core.ui.components.TogglePill
import tm.perde.core.ui.keyboard.KeyboardGeometry
import tm.perde.core.ui.keyboard.KeyboardViewport
import tm.perde.core.ui.keyboard.MiniMap
import tm.perde.core.ui.keyboard.PianoKeyboard
import tm.perde.core.ui.preferences.KeyboardLayout
import tm.perde.core.ui.preferences.PlayerPreferences
import tm.perde.core.ui.stage.Stage
import tm.perde.core.ui.stage.StageLoop
import tm.perde.core.ui.stage.StageState
import tm.perde.core.ui.theme.BodoniModa
import tm.perde.core.ui.theme.LocalPerdeColors

@Serializable
data object PlayRoute

private val WHITE_KEY_WIDTH = 50.dp

@Composable
fun PlayScreen(
    onOpenSongs: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: PlayViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleStartEffect(viewModel) {
        viewModel.onShown()
        onStopOrDispose { viewModel.onHidden() }
    }
    val pickSoundFont = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importSoundFont(uri)
    }
    StageLoop(viewModel.stage, viewModel::loudness, onFrame = { state.metronome })
    LaunchedEffect(state.metronome) { viewModel.stage.wake() }
    PlayContent(
        state = state,
        stage = viewModel.stage,
        notes = viewModel.notes,
        beat = viewModel::beat,
        actions = remember(viewModel, onOpenSongs, onOpenLibrary, onOpenSettings) {
            PlayActions(
                openSongs = onOpenSongs,
                openLibrary = onOpenLibrary,
                openSettings = onOpenSettings,
                setPedal = viewModel::setPedal,
                toggleRecording = viewModel::toggleRecording,
                toggleMetronome = viewModel::toggleMetronome,
                change = viewModel::change,
                preview = viewModel::preview,
                pickSoundFont = { pickSoundFont.launch(arrayOf("*/*")) },
                messageShown = viewModel::messageShown,
            )
        },
    )
}

class PlayActions(
    val openSongs: () -> Unit = {},
    val openLibrary: () -> Unit = {},
    val openSettings: () -> Unit = {},
    val setPedal: (Pedal, Boolean) -> Unit = { _, _ -> },
    val toggleRecording: () -> Unit = {},
    val toggleMetronome: () -> Unit = {},
    val change: ((PlayerPreferences) -> PlayerPreferences) -> Unit = {},
    val preview: (SoundSettings) -> Unit = {},
    val pickSoundFont: () -> Unit = {},
    val messageShown: () -> Unit = {},
)

internal enum class Panel { Instruments, Themes, Sound, Keyboard, Metronome }

@Composable
internal fun PlayContent(
    state: PlayUiState,
    stage: StageState,
    notes: NoteSink,
    beat: () -> Int,
    actions: PlayActions,
    initialPanel: Panel? = null,
) {
    val colors = LocalPerdeColors.current
    val preferences = state.preferences
    var panel by rememberSaveable { mutableStateOf(initialPanel) }
    // Keeps the last panel's content while it slides out.
    var shownPanel by remember { mutableStateOf(initialPanel ?: Panel.Instruments) }

    Box(Modifier.fillMaxSize().background(colors.lacquer)) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
        ) {
            val visible = (maxWidth / WHITE_KEY_WIDTH).coerceIn(7f, 30f)
            // Middle C sits near the center; a second row starts out an octave and a half lower.
            val main = rememberSaveable(saver = KeyboardViewport.Saver) {
                KeyboardViewport(KeyboardGeometry.whiteIndexOf(60) - visible * 0.42f, visible)
            }
            val second = rememberSaveable(saver = KeyboardViewport.Saver) {
                KeyboardViewport(KeyboardGeometry.whiteIndexOf(60) - visible * 0.42f - 10f, visible)
            }
            val single = preferences.layout == KeyboardLayout.Single
            val keyLength: Dp = if (single) {
                minOf(maxHeight * 0.5f, 330.dp)
            } else {
                minOf(maxHeight * 0.355f, 250.dp)
            }
            Column(Modifier.fillMaxSize()) {
                if (preferences.layout == KeyboardLayout.Duet) {
                    // The partner sits opposite, so this row is turned around for them.
                    Keys(notes, stage, second, preferences, Modifier.fillMaxWidth().height(keyLength).graphicsLayer { rotationZ = 180f })
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    Stage(stage, if (preferences.layout == KeyboardLayout.Double) second else main, Modifier.fillMaxSize())
                    Rail(
                        state = state,
                        actions = actions,
                        stage = stage,
                        beat = beat,
                        onPanel = {
                            shownPanel = it
                            panel = it
                        },
                    )
                    if (single) {
                        StageCenter(state, Modifier.align(Alignment.Center).padding(top = 40.dp))
                    }
                }
                if (preferences.layout == KeyboardLayout.Double) {
                    Keys(notes, stage, second, preferences, Modifier.fillMaxWidth().height(keyLength))
                }
                PedalRow(state, actions, main, stage)
                Keys(notes, stage, main, preferences, Modifier.fillMaxWidth().height(keyLength))
            }
        }
        PlayPanel(
            panel = panel,
            shown = shownPanel,
            state = state,
            actions = actions,
            onClose = { panel = null },
        )
        Message(state.message, actions, Modifier.align(Alignment.TopCenter))
    }
}

@Composable
private fun Keys(
    notes: NoteSink,
    stage: StageState,
    viewport: KeyboardViewport,
    preferences: PlayerPreferences,
    modifier: Modifier,
) {
    val first = KeyboardGeometry.whiteNoteAt(viewport.firstWhite.roundToInt())
    val last = KeyboardGeometry.whiteNoteAt((viewport.firstWhite + viewport.visibleWhites).roundToInt() - 1)
    PianoKeyboard(
        notes = notes,
        stage = stage,
        viewport = viewport,
        naming = preferences.naming,
        touchCurve = preferences.touchCurve,
        description = stringResource(
            R.string.keyboard_description,
            keyName(first, preferences.naming),
            keyName(last, preferences.naming),
        ),
        modifier = modifier,
    )
}

/** Descriptions need a name even when the keys themselves are unlabeled. */
private fun keyName(note: Int, naming: NoteNaming): String =
    pitchName(note, if (naming == NoteNaming.Off) NoteNaming.Letters else naming) + octaveOf(note)

@Composable
private fun Rail(
    state: PlayUiState,
    actions: PlayActions,
    stage: StageState,
    beat: () -> Int,
    onPanel: (Panel) -> Unit,
) {
    val colors = LocalPerdeColors.current
    Row(
        Modifier
            .fillMaxWidth()
            // Keeps the icons readable over a bright sky.
            .background(Brush.verticalGradient(listOf(colors.lacquer.copy(alpha = 0.55f), Color.Transparent)))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
            .padding(horizontal = 10.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Pill(stringResource(R.string.songs), actions.openSongs, icon = CoreR.drawable.ic_songs, strong = true)
        Spacer(Modifier.width(8.dp))
        Pill(
            stringResource(state.preferences.instrument.label),
            { onPanel(Panel.Instruments) },
            Modifier.widthIn(max = 190.dp),
        )
        if (state.loading < 1f) {
            CircularProgressIndicator(
                progress = { state.loading },
                color = colors.accent,
                trackColor = colors.panelLine,
                strokeWidth = 2.5.dp,
                modifier = Modifier.padding(start = 10.dp).size(20.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        RailIcon(CoreR.drawable.ic_palette, stringResource(R.string.themes), { onPanel(Panel.Themes) }, tint = colors.accent)
        RailIcon(CoreR.drawable.ic_library, stringResource(R.string.my_music), actions.openLibrary)
        RailIcon(
            if (state.recording) CoreR.drawable.ic_stop else CoreR.drawable.ic_record,
            stringResource(if (state.recording) R.string.stop_recording else R.string.record),
            actions.toggleRecording,
            tint = Color(0xFFFF5A4F),
        )
        Box(contentAlignment = Alignment.Center) {
            RailIcon(
                CoreR.drawable.ic_metronome,
                stringResource(R.string.metronome),
                { onPanel(Panel.Metronome) },
                active = state.metronome,
            )
            if (state.metronome) BeatDots(state.preferences.beatsPerBar, beat, stage, Modifier.align(Alignment.BottomCenter))
        }
        RailIcon(CoreR.drawable.ic_keyboard, stringResource(R.string.keyboard), { onPanel(Panel.Keyboard) })
        RailIcon(CoreR.drawable.ic_sound, stringResource(R.string.sound), { onPanel(Panel.Sound) })
        RailIcon(CoreR.drawable.ic_tune, stringResource(R.string.settings), actions.openSettings)
    }
}

@Composable
private fun BeatDots(beats: Int, beat: () -> Int, stage: StageState, modifier: Modifier) {
    val colors = LocalPerdeColors.current
    Spacer(
        modifier.size(width = 40.dp, height = 6.dp).drawBehind {
            stage.frame
            val now = beat()
            val step = size.width / beats
            for (i in 0 until beats) {
                drawCircle(
                    if (i == now) colors.accent else colors.textMuted,
                    if (i == now) 3.dp.toPx() else 1.5.dp.toPx(),
                    Offset(step * (i + 0.5f), size.height / 2),
                )
            }
        },
    )
}

/** The chord that is being played, or a notice when the piano cannot be heard. */
@Composable
private fun StageCenter(state: PlayUiState, modifier: Modifier) {
    val colors = LocalPerdeColors.current
    val notice = when (state.audio) {
        AudioState.Interrupted -> stringResource(R.string.audio_interrupted)
        AudioState.Unavailable -> stringResource(R.string.audio_unavailable)
        else -> null
    }
    if (notice != null) {
        Text(
            notice,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.text,
            modifier = modifier
                .background(colors.panel.copy(alpha = 0.9f))
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
        return
    }
    AnimatedContent(
        targetState = state.chord?.name(state.preferences.naming),
        transitionSpec = {
            (fadeIn(tween(160)) togetherWith fadeOut(tween(420))).using(SizeTransform(clip = false))
        },
        contentAlignment = Alignment.Center,
        label = "chord",
        modifier = modifier,
    ) { name ->
        Text(
            name.orEmpty(),
            style = TextStyle(
                fontFamily = BodoniModa,
                fontSize = 46.sp,
                color = colors.text,
                shadow = Shadow(colors.lacquer.copy(alpha = 0.7f), blurRadius = 18f),
            ),
        )
    }
}

@Composable
private fun PedalRow(state: PlayUiState, actions: PlayActions, viewport: KeyboardViewport, stage: StageState) {
    val colors = LocalPerdeColors.current
    BoxWithConstraints(Modifier.fillMaxWidth().background(colors.lacquer)) {
        val more = when {
            maxWidth >= 1100.dp -> listOf(Pedal.Sostenuto, Pedal.Soft)
            maxWidth >= 860.dp -> listOf(Pedal.Soft)
            else -> emptyList()
        }
        val sliderWidth = (maxWidth * 0.22f).coerceIn(120.dp, 230.dp)
        Row(
            Modifier.height(44.dp).padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TogglePill(stringResource(R.string.sustain), Pedal.Sustain in state.pedals, { actions.setPedal(Pedal.Sustain, it) })
            SustainLevel(state, actions, Modifier.width(sliderWidth))
            for (pedal in more) {
                TogglePill(stringResource(pedal.label), pedal in state.pedals, { actions.setPedal(pedal, it) })
            }
            MiniMap(
                viewport,
                stage,
                stringResource(R.string.minimap),
                Modifier.weight(1f).fillMaxHeight().padding(vertical = 4.dp),
            )
        }
    }
}

/** How long the pedal lets notes ring. Touching it presses the pedal, or it would do nothing. */
@Composable
private fun SustainLevel(state: PlayUiState, actions: PlayActions, modifier: Modifier) {
    val colors = LocalPerdeColors.current
    val sound = state.preferences.sound
    val on = Pedal.Sustain in state.pedals
    var shown by remember(sound.sustain) { mutableFloatStateOf(sound.sustain) }
    val percent = stringResource(R.string.percent, (shown * 100).roundToInt())
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        CompactSlider(
            value = sound.sustain,
            label = stringResource(R.string.sustain_level),
            valueText = percent,
            enabled = on,
            onChange = {
                shown = it
                if (!on) actions.setPedal(Pedal.Sustain, true)
                actions.preview(sound.copy(sustain = it))
            },
            onDone = { level -> actions.change { it.copy(sound = it.sound.copy(sustain = level)) } },
            modifier = Modifier.weight(1f),
        )
        Text(
            percent,
            style = MaterialTheme.typography.labelLarge,
            color = if (on) colors.text else colors.textMuted,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.width(46.dp),
        )
    }
}

@Composable
private fun Message(message: PlayMessage?, actions: PlayActions, modifier: Modifier) {
    val colors = LocalPerdeColors.current
    var last by remember { mutableStateOf(message) }
    if (message != null) last = message
    LaunchedEffect(message) {
        if (message != null) {
            delay(5_000)
            actions.messageShown()
        }
    }
    AnimatedVisibility(message != null, modifier.padding(top = 56.dp), enter = fadeIn(), exit = fadeOut()) {
        Row(
            Modifier
                .background(colors.panel, RoundedCornerShape(12.dp))
                .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val saved = last is PlayMessage.Saved
            Text(
                when (last) {
                    is PlayMessage.Saved -> stringResource(R.string.recording_saved)
                    PlayMessage.NothingRecorded -> stringResource(R.string.nothing_recorded)
                    PlayMessage.SoundFontLoaded -> stringResource(R.string.soundfont_loaded)
                    PlayMessage.SoundFontFailed, null -> stringResource(R.string.soundfont_failed)
                },
                style = MaterialTheme.typography.bodyLarge,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            if (saved) Pill(stringResource(R.string.listen), actions.openLibrary)
        }
    }
}
