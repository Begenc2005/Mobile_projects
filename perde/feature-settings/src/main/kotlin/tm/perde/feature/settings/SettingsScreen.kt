package tm.perde.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import tm.perde.core.audio.AudioReport
import tm.perde.core.midi.NoteNaming
import tm.perde.core.ui.R as CoreR
import tm.perde.core.ui.preferences.PlayerPreferences
import tm.perde.core.ui.preferences.TouchCurve
import tm.perde.core.ui.theme.LocalPerdeColors

@Serializable
data object SettingsRoute

@Composable
fun SettingsScreen(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SettingsContent(
        state = state,
        onBack = onBack,
        onNaming = viewModel::setNaming,
        onTouchCurve = viewModel::setTouchCurve,
        onA4 = viewModel::setA4,
        onReferenceTone = viewModel::playReferenceTone,
        onResetMeasurements = viewModel::resetMeasurements,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsContent(
    state: SettingsUiState,
    onBack: () -> Unit,
    onNaming: (NoteNaming) -> Unit,
    onTouchCurve: (TouchCurve) -> Unit,
    onA4: (Int) -> Unit,
    onReferenceTone: () -> Unit,
    onResetMeasurements: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.headlineMedium,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painterResource(CoreR.drawable.ic_back),
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                Section(stringResource(R.string.key_labels)) {
                    Choice(
                        options = NoteNaming.entries,
                        selected = state.preferences.naming,
                        label = { stringResource(it.label) },
                        onSelect = onNaming,
                    )
                }
                HorizontalDivider()
                Section(stringResource(R.string.touch_response), stringResource(R.string.touch_response_hint)) {
                    Choice(
                        options = TouchCurve.entries,
                        selected = state.preferences.touchCurve,
                        label = { stringResource(it.label) },
                        onSelect = onTouchCurve,
                    )
                }
                HorizontalDivider()
                Tuning(state.preferences.a4Hz, onA4, onReferenceTone)
                HorizontalDivider()
                Measurements(state.report, onResetMeasurements)
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

private val NoteNaming.label: Int
    get() = when (this) {
        NoteNaming.Solfege -> R.string.naming_solfege
        NoteNaming.Letters -> R.string.naming_letters
        NoteNaming.Off -> R.string.naming_off
    }

private val TouchCurve.label: Int
    get() = when (this) {
        TouchCurve.Light -> R.string.touch_light
        TouchCurve.Balanced -> R.string.touch_balanced
        TouchCurve.Firm -> R.string.touch_firm
    }

@Composable
private fun Section(title: String, hint: String? = null, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 20.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        if (hint != null) {
            Text(
                hint,
                style = MaterialTheme.typography.bodyMedium,
                color = LocalPerdeColors.current.textMuted,
            )
        }
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun <T> Choice(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    val colors = LocalPerdeColors.current
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = option == selected,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = colors.brass,
                    activeContentColor = colors.onBrass,
                    inactiveContainerColor = colors.panel,
                    inactiveContentColor = colors.text,
                ),
                label = { Text(label(option), maxLines = 1) },
            )
        }
    }
}

@Composable
private fun Tuning(a4Hz: Int, onA4: (Int) -> Unit, onReferenceTone: () -> Unit) {
    // Follows the finger while dragging, then the stored value.
    val slider = remember(a4Hz) {
        SliderState(
            value = a4Hz.toFloat(),
            trackRange = PlayerPreferences.MIN_A4.toFloat()..PlayerPreferences.MAX_A4.toFloat(),
        )
    }
    val shown = stringResource(R.string.hertz, slider.value.roundToInt())
    val title = stringResource(R.string.tuning)
    Section(title, stringResource(R.string.tuning_hint)) {
        Text(shown, style = MaterialTheme.typography.titleMedium)
        Slider(
            state = slider,
            onValueChange = { slider.value = it },
            onValueChangeFinished = { onA4(slider.value.roundToInt()) },
            colors = SliderDefaults.colors(
                inactiveTrackColor = LocalPerdeColors.current.panelLine,
            ),
            modifier = Modifier.semantics {
                contentDescription = title
                stateDescription = shown
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onReferenceTone) { Text(stringResource(R.string.play_reference)) }
            TextButton(
                onClick = { onA4(PlayerPreferences.DEFAULT_A4) },
                enabled = a4Hz != PlayerPreferences.DEFAULT_A4,
            ) { Text(stringResource(R.string.reset_tuning)) }
        }
    }
}

@Composable
private fun Measurements(report: AudioReport?, onReset: () -> Unit) {
    Section(stringResource(R.string.latency), stringResource(R.string.latency_hint)) {
        if (report == null) return@Section // the first reading arrives within a frame or two
        if (!report.running) {
            Text(
                stringResource(R.string.audio_not_running),
                style = MaterialTheme.typography.bodyLarge,
            )
            return@Section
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
        TextButton(onClick = onReset) { Text(stringResource(R.string.reset_measurements)) }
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
            color = if (strong) LocalPerdeColors.current.brass else LocalPerdeColors.current.text,
            textAlign = TextAlign.End,
        )
    }
}
