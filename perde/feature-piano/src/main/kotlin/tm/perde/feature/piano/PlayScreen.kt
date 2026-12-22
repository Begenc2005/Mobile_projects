package tm.perde.feature.piano

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import tm.perde.core.audio.AudioState
import tm.perde.core.audio.NoteSink
import tm.perde.core.midi.NoteNaming
import tm.perde.core.midi.PianoRange
import tm.perde.core.midi.octaveOf
import tm.perde.core.midi.pitchName
import tm.perde.core.ui.R as CoreR
import tm.perde.core.ui.theme.BodoniModa
import tm.perde.core.ui.theme.LocalPerdeColors
import tm.perde.core.ui.theme.PerdeColors
import tm.perde.feature.piano.keyboard.KeyboardGeometry
import tm.perde.feature.piano.keyboard.PianoKeyboard

@Serializable
data object PlayRoute

private val WHITE_KEY_WIDTH = 52.dp
private val MAX_KEY_LENGTH = 340.dp
private const val MIN_VISIBLE_WHITES = 7

@Composable
fun PlayScreen(onOpenSettings: () -> Unit, viewModel: PlayViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    PlayContent(
        state = state,
        notes = viewModel.notes,
        onShiftOctave = viewModel::shiftOctave,
        onToggleSustain = viewModel::toggleSustain,
        onOpenSettings = onOpenSettings,
    )
}

@Composable
internal fun PlayContent(
    state: PlayUiState,
    notes: NoteSink,
    onShiftOctave: (octaves: Int, visibleWhites: Int) -> Unit,
    onToggleSustain: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = LocalPerdeColors.current
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(colors.lacquer)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
    ) {
        val visibleWhites = visibleWhitesFor(maxWidth)
        val firstWhite =
            (state.firstWhite ?: defaultFirstWhite(visibleWhites))
                .coerceIn(0, PianoRange.WHITE_COUNT - visibleWhites)
        val landscape = maxWidth > maxHeight
        val keyLength =
            (maxHeight * if (landscape) 0.68f else 0.46f).coerceAtMost(MAX_KEY_LENGTH)

        Column(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxWidth().lacquer(colors)) {
                ControlRail(
                    state = state,
                    firstWhite = firstWhite,
                    visibleWhites = visibleWhites,
                    onShiftOctave = { onShiftOctave(it, visibleWhites) },
                    onToggleSustain = onToggleSustain,
                    onOpenSettings = onOpenSettings,
                )
                MakersName(Modifier.weight(1f).fillMaxWidth())
            }
            PianoKeyboard(
                notes = notes,
                firstWhite = firstWhite.toFloat(),
                visibleWhites = visibleWhites.toFloat(),
                naming = state.naming,
                touchCurve = state.touchCurve,
                description = stringResource(
                    R.string.keyboard_description,
                    rangeName(firstWhite, state.naming),
                    rangeName(firstWhite + visibleWhites - 1, state.naming),
                ),
                modifier = Modifier.fillMaxWidth().height(keyLength),
            )
        }
    }
}

internal fun visibleWhitesFor(width: Dp): Int =
    (width / WHITE_KEY_WIDTH).roundToInt().coerceIn(MIN_VISIBLE_WHITES, PianoRange.WHITE_COUNT)

/** Range labels need a name even when the keys themselves are unlabeled. */
private fun rangeName(white: Int, naming: NoteNaming): String {
    val note = KeyboardGeometry.whiteNoteAt(white)
    return pitchName(note, if (naming == NoteNaming.Off) NoteNaming.Letters else naming) +
        octaveOf(note)
}

@Composable
private fun ControlRail(
    state: PlayUiState,
    firstWhite: Int,
    visibleWhites: Int,
    onShiftOctave: (Int) -> Unit,
    onToggleSustain: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = LocalPerdeColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { onShiftOctave(-1) }, enabled = firstWhite > 0) {
            Icon(
                painterResource(CoreR.drawable.ic_chevron_left),
                contentDescription = stringResource(R.string.octave_down),
            )
        }
        Text(
            text = stringResource(
                R.string.visible_range,
                rangeName(firstWhite, state.naming),
                rangeName(firstWhite + visibleWhites - 1, state.naming),
            ),
            style = MaterialTheme.typography.labelLarge,
            color = colors.text,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.widthIn(min = 84.dp),
        )
        IconButton(
            onClick = { onShiftOctave(1) },
            enabled = firstWhite + visibleWhites < PianoRange.WHITE_COUNT,
        ) {
            Icon(
                painterResource(CoreR.drawable.ic_chevron_right),
                contentDescription = stringResource(R.string.octave_up),
            )
        }
        Box(Modifier.weight(1f).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            AudioNotice(state.audio)
        }
        FilterChip(
            selected = state.sustain,
            onClick = onToggleSustain,
            label = { Text(stringResource(R.string.sustain)) },
            colors = FilterChipDefaults.filterChipColors(
                containerColor = colors.panel,
                labelColor = colors.text,
                selectedContainerColor = colors.brass,
                selectedLabelColor = colors.onBrass,
            ),
        )
        IconButton(onClick = onOpenSettings) {
            Icon(
                painterResource(CoreR.drawable.ic_tune),
                contentDescription = stringResource(R.string.settings),
            )
        }
    }
}

/** Only speaks up when the piano cannot be heard, and says what to do about it. */
@Composable
private fun AudioNotice(audio: AudioState) {
    val message = when (audio) {
        AudioState.Interrupted -> R.string.audio_interrupted
        AudioState.Unavailable -> R.string.audio_unavailable
        AudioState.Starting, AudioState.Running, AudioState.Stopped -> null
    }
    AnimatedVisibility(visible = message != null, enter = fadeIn(), exit = fadeOut()) {
        Text(
            text = message?.let { stringResource(it) }.orEmpty(),
            style = MaterialTheme.typography.bodyMedium,
            color = LocalPerdeColors.current.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

/** The polished board above the keys: dark, with a soft lamp reflection on its curve. */
private fun Modifier.lacquer(colors: PerdeColors): Modifier = drawBehind {
    drawRect(
        Brush.verticalGradient(
            0f to colors.lacquer,
            0.75f to colors.lacquerSheen,
            1f to colors.lacquer,
        ),
    )
    drawRect(
        Brush.horizontalGradient(
            0.1f to Color.Transparent,
            0.5f to colors.text.copy(alpha = 0.05f),
            0.9f to Color.Transparent,
        ),
    )
}

/** The maker's name, inlaid in brass where a real piano has it. */
@Composable
private fun MakersName(modifier: Modifier = Modifier) {
    val colors = LocalPerdeColors.current
    BoxWithConstraints(modifier, contentAlignment = Alignment.BottomCenter) {
        val nameSize = min(maxHeight * 0.42f, 34.dp)
        val nameInset = min(maxHeight * 0.2f, 18.dp)
        // Part of the instrument's finish, so it follows the board, not the font size setting.
        val nameSp = with(LocalDensity.current) { nameSize.toSp() }
        if (nameSize >= 14.dp) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom,
            ) {
                Text(
                    text = "Perde",
                    fontFamily = BodoniModa,
                    fontSize = nameSp,
                    lineHeight = nameSp * 1.1f,
                    letterSpacing = 1.5.sp,
                    color = colors.brass,
                    modifier = Modifier.clearAndSetSemantics { },
                )
                Spacer(Modifier.height(nameInset))
            }
        }
    }
}
