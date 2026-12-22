package tm.perde.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import tm.perde.core.audio.AudioReport
import tm.perde.core.ui.R as CoreR
import tm.perde.core.ui.components.Choice
import tm.perde.core.ui.components.LabeledSlider
import tm.perde.core.ui.components.PanelSection
import tm.perde.core.ui.components.Pill
import tm.perde.core.ui.components.RailIcon
import tm.perde.core.ui.components.SwitchRow
import tm.perde.core.ui.preferences.PlayerPreferences
import tm.perde.core.ui.preferences.TouchCurve
import tm.perde.core.ui.theme.LocalPerdeColors
import tm.perde.core.ui.theme.ThemeId
import tm.perde.core.ui.theme.colorsOf

@Serializable
data object SettingsRoute

@Composable
fun SettingsScreen(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SettingsContent(
        state = state,
        onBack = onBack,
        onChange = viewModel::change,
        onReferenceTone = viewModel::playReferenceTone,
        onResetMeasurements = viewModel::resetMeasurements,
    )
}

@Composable
internal fun SettingsContent(
    state: SettingsUiState,
    onBack: () -> Unit,
    onChange: ((PlayerPreferences) -> PlayerPreferences) -> Unit,
    onReferenceTone: () -> Unit,
    onResetMeasurements: () -> Unit,
) {
    val colors = LocalPerdeColors.current
    val preferences = state.preferences
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.lacquer)
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RailIcon(CoreR.drawable.ic_back, stringResource(R.string.back), onBack)
            Text(
                stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(start = 6.dp).semantics { heading() },
            )
        }
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 6.dp)) {
            PanelSection(stringResource(R.string.theme)) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    for (id in ThemeId.entries) {
                        ThemeSwatch(id, id == preferences.theme) { onChange { it.copy(theme = id) } }
                    }
                }
                SwitchRow(
                    stringResource(R.string.reduce_motion),
                    preferences.reduceMotion,
                    { on -> onChange { it.copy(reduceMotion = on) } },
                    hint = stringResource(R.string.reduce_motion_hint),
                )
            }
            PanelSection(stringResource(R.string.touch_response), stringResource(R.string.touch_response_hint)) {
                Choice(
                    options = TouchCurve.entries,
                    selected = preferences.touchCurve,
                    label = { stringResource(it.label) },
                    onSelect = { curve -> onChange { it.copy(touchCurve = curve) } },
                )
            }
            PanelSection(stringResource(R.string.tuning), stringResource(R.string.tuning_hint)) {
                LabeledSlider(
                    title = stringResource(R.string.pitch_of_a),
                    value = preferences.a4Hz.toFloat(),
                    range = PlayerPreferences.MIN_A4.toFloat()..PlayerPreferences.MAX_A4.toFloat(),
                    format = { stringResource(R.string.hertz, it.roundToInt()) },
                    onChange = { },
                    onDone = { hz -> onChange { it.copy(a4Hz = hz.roundToInt()) } },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(stringResource(R.string.play_reference), onReferenceTone)
                    Pill(
                        stringResource(R.string.reset_tuning),
                        { onChange { it.copy(a4Hz = PlayerPreferences.DEFAULT_A4) } },
                        enabled = preferences.a4Hz != PlayerPreferences.DEFAULT_A4,
                    )
                }
            }
            Measurements(state.report, onResetMeasurements)
            PanelSection(stringResource(R.string.credits)) {
                Text(
                    stringResource(R.string.credits_text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textMuted,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private val TouchCurve.label: Int
    get() = when (this) {
        TouchCurve.Light -> R.string.touch_light
        TouchCurve.Balanced -> R.string.touch_balanced
        TouchCurve.Firm -> R.string.touch_firm
    }

private val ThemeId.label: Int
    get() = when (this) {
        ThemeId.ConcertHall -> R.string.theme_concert_hall
        ThemeId.NeonNight -> R.string.theme_neon_night
        ThemeId.MinimalWhite -> R.string.theme_minimal_white
        ThemeId.ClassicWood -> R.string.theme_classic_wood
        ThemeId.Cosmic -> R.string.theme_cosmic
    }

/** A tiny stage: the curtain, three lit notes and the keys in the colors of the theme. */
@Composable
private fun ThemeSwatch(id: ThemeId, selected: Boolean, onSelect: () -> Unit) {
    val current = LocalPerdeColors.current
    val c = colorsOf(id)
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier.width(112.dp).selectable(selected, role = Role.RadioButton, onClick = onSelect),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(68.dp)
                .clip(shape)
                .drawBehind {
                    drawRect(Brush.horizontalGradient(listOf(c.curtainShadow, c.curtain, c.curtainShadow)))
                    val keysTop = size.height * 0.66f
                    val key = size.width / 7
                    for ((i, glow) in listOf(1 to c.glowLow, 3 to c.glowMid, 5 to c.glowHigh)) {
                        drawRoundRect(
                            glow,
                            Offset((i + 0.22f) * key, keysTop * (0.55f - 0.09f * i)),
                            Size(key * 0.56f, keysTop * 0.42f),
                            CornerRadius(3.dp.toPx()),
                        )
                    }
                    drawRect(c.keyBed, Offset(0f, keysTop), Size(size.width, size.height - keysTop))
                    for (i in 0 until 7) {
                        drawRect(
                            c.ivory,
                            Offset(i * key + 0.5.dp.toPx(), keysTop + 2.dp.toPx()),
                            Size(key - 1.dp.toPx(), size.height),
                        )
                    }
                    drawRect(c.felt, Offset(0f, keysTop), Size(size.width, 2.dp.toPx()))
                }
                .border(if (selected) 2.5.dp else 1.dp, if (selected) current.accent else current.panelLine, shape),
        )
        Text(
            stringResource(id.label),
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) current.accent else current.text,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 6.dp),
        )
    }
}

@Composable
private fun Measurements(report: AudioReport?, onReset: () -> Unit) {
    PanelSection(stringResource(R.string.latency), stringResource(R.string.latency_hint)) {
        if (report == null) return@PanelSection // the first reading arrives within a frame or two
        if (!report.running) {
            Text(
                stringResource(R.string.audio_not_running),
                style = MaterialTheme.typography.bodyLarge,
            )
            return@PanelSection
        }
        val unknown = stringResource(R.string.not_measured)
        val measured = report.measuredNotes > 0
        Reading(
            stringResource(R.string.total_latency),
            report.totalLatencyMs?.let { stringResource(R.string.milliseconds, it) } ?: unknown,
            strong = true,
        )
        Reading(
            stringResource(R.string.touch_to_engine),
            if (measured) {
                stringResource(
                    R.string.average_and_worst,
                    report.averageInputDelayMs,
                    report.maxInputDelayMs,
                )
            } else {
                unknown
            },
        )
        Reading(
            stringResource(R.string.engine_to_output),
            report.outputLatencyMs?.let { stringResource(R.string.milliseconds, it) } ?: unknown,
        )
        Reading(stringResource(R.string.underruns), report.underruns.toString())
        Reading(
            stringResource(R.string.peak_load),
            stringResource(R.string.percent, (report.peakLoad * 100).roundToInt()),
        )
        Reading(
            stringResource(R.string.stream),
            stringResource(
                R.string.stream_value,
                if (report.aaudio) "AAudio" else "OpenSL ES",
                stringResource(if (report.exclusive) R.string.exclusive else R.string.shared),
                report.sampleRate,
            ),
        )
        Reading(
            stringResource(R.string.buffer),
            stringResource(R.string.buffer_value, report.bufferFrames, report.framesPerBurst),
        )
        Spacer(Modifier.height(6.dp))
        Pill(stringResource(R.string.reset_measurements), onReset)
    }
}

@Composable
private fun Reading(name: String, value: String, strong: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp).semantics(mergeDescendants = true) { },
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            name,
            style = MaterialTheme.typography.bodyLarge,
            color = LocalPerdeColors.current.textMuted,
            modifier = Modifier.weight(1f),
        )
        Text(
            value,
            style = if (strong) {
                MaterialTheme.typography.titleMedium
            } else {
                MaterialTheme.typography.bodyLarge
            },
            color = if (strong) LocalPerdeColors.current.accent else LocalPerdeColors.current.text,
            textAlign = TextAlign.End,
        )
    }
}
