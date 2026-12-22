package tm.perde.feature.settings

import androidx.activity.compose.LocalActivity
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import tm.perde.core.ui.Language
import tm.perde.core.ui.Languages
import tm.perde.core.ui.R as CoreR
import tm.perde.core.ui.components.Chips
import tm.perde.core.ui.components.Choice
import tm.perde.core.ui.components.LabeledSlider
import tm.perde.core.ui.components.PanelSection
import tm.perde.core.ui.components.Pill
import tm.perde.core.ui.components.RailIcon
import tm.perde.core.ui.components.SwitchRow
import tm.perde.core.ui.components.ThemePreview
import tm.perde.core.ui.components.takesFirstFocus
import tm.perde.core.ui.preferences.PlayerPreferences
import tm.perde.core.ui.preferences.TouchCurve
import tm.perde.core.ui.theme.LocalPerdeColors
import tm.perde.core.ui.theme.ThemeId
import tm.perde.core.ui.theme.colorsOf
import tm.perde.core.ui.theme.label

@Serializable
data object SettingsRoute

@Composable
fun SettingsScreen(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    var language by remember { mutableStateOf(activity?.let(Languages::chosen)) }
    SettingsContent(
        language = language,
        onLanguage = {
            if (activity != null && it != language) {
                language = it
                Languages.choose(activity, it)
            }
        },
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
    /** Null follows the phone. */
    language: Language? = null,
    onLanguage: (Language?) -> Unit = {},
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
                modifier = Modifier.padding(start = 6.dp).takesFirstFocus().semantics { heading() },
            )
        }
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 6.dp)) {
            PanelSection(stringResource(R.string.language)) {
                Chips(
                    listOf(null) + Language.entries,
                    language,
                    // Every language under its own name: whoever needs it can read it.
                    label = { it?.ownName ?: stringResource(R.string.language_of_phone) },
                    onSelect = onLanguage,
                )
            }
            PanelSection(stringResource(R.string.theme)) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    for (id in ThemeId.entries) {
                        ThemePreview(
                            id,
                            stringResource(id.label),
                            selected = id == preferences.theme,
                            onSelect = { onChange { it.copy(theme = id) } },
                            modifier = Modifier.width(188.dp),
                            height = 104.dp,
                            moving = !preferences.reduceMotion,
                        )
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
