package tm.perde.feature.learn.practice

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.DateFormatSymbols
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import tm.perde.core.audio.PracticeDiary
import tm.perde.core.midi.library.MusicLibrary
import tm.perde.core.ui.R as CoreR
import tm.perde.core.ui.components.RailIcon
import tm.perde.core.ui.components.Stepper
import tm.perde.core.ui.components.springy
import tm.perde.core.ui.preferences.PlayerPreferences
import tm.perde.core.ui.preferences.PreferencesRepository
import tm.perde.core.ui.theme.LocalPerdeColors
import tm.perde.core.ui.theme.TitleFace
import tm.perde.feature.learn.R
import tm.perde.feature.learn.Stars

@Serializable
data object PracticeRoute

data class PracticeUiState(
    val summary: PracticeSummary = PracticeSummary(),
    val goalMinutes: Int = 15,
    val today: Long = 0,
    /** Best stars of each exercise over all levels. */
    val stars: Map<Exercise, Int> = emptyMap(),
    val calm: Boolean = false,
)

@HiltViewModel
class PracticeViewModel @Inject constructor(
    library: MusicLibrary,
    diary: PracticeDiary,
    private val preferences: PreferencesRepository,
) : ViewModel() {
    init {
        diary.flush() // so that the last few notes are counted too
    }

    val state: StateFlow<PracticeUiState> =
        combine(library.practice, library.scores, preferences.preferences) { days, scores, prefs ->
            val today = PracticeDiary.today()
            PracticeUiState(
                PracticeSummary.of(days.associate { it.day to it.seconds }, today),
                prefs.dailyGoal,
                today,
                Exercise.entries.associateWith { e -> (1..3).maxOf { scores[e.scoreId(it)]?.stars ?: 0 } },
                prefs.reduceMotion,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PracticeUiState())

    fun setGoal(minutes: Int) {
        viewModelScope.launch {
            preferences.update { it.copy(dailyGoal = minutes.coerceIn(PlayerPreferences.MIN_GOAL, PlayerPreferences.MAX_GOAL)) }
        }
    }
}

@Composable
fun PracticeScreen(
    onBack: () -> Unit,
    onOpen: (Exercise) -> Unit,
    viewModel: PracticeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    PracticeContent(state, onBack, onOpen, viewModel::setGoal)
}

internal val Exercise.title: Int
    get() = when (this) {
        Exercise.Echo -> R.string.exercise_echo
        Exercise.Reading -> R.string.exercise_reading
        Exercise.FindNote -> R.string.exercise_find
        Exercise.Intervals -> R.string.exercise_intervals
        Exercise.Chords -> R.string.exercise_chords
    }

internal val Exercise.hint: Int
    get() = when (this) {
        Exercise.Echo -> R.string.exercise_echo_hint
        Exercise.Reading -> R.string.exercise_reading_hint
        Exercise.FindNote -> R.string.exercise_find_hint
        Exercise.Intervals -> R.string.exercise_intervals_hint
        Exercise.Chords -> R.string.exercise_chords_hint
    }

@get:DrawableRes
private val Exercise.icon: Int
    get() = when (this) {
        Exercise.Echo -> CoreR.drawable.ic_repeat
        Exercise.Reading -> CoreR.drawable.clef_treble
        Exercise.FindNote -> CoreR.drawable.ic_ear
        Exercise.Intervals -> CoreR.drawable.ic_songs
        Exercise.Chords -> CoreR.drawable.ic_keyboard
    }

@Composable
internal fun PracticeContent(
    state: PracticeUiState,
    onBack: () -> Unit,
    onOpen: (Exercise) -> Unit,
    onGoal: (Int) -> Unit,
) {
    val colors = LocalPerdeColors.current
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.lacquer)
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RailIcon(CoreR.drawable.ic_back, stringResource(R.string.back), onBack)
            Text(
                stringResource(R.string.practice_title),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(start = 10.dp).semantics { heading() },
            )
        }
        Spacer(Modifier.height(8.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth > 680.dp
            if (maxWidth > 560.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(if (wide) 36.dp else 20.dp)) {
                    Diary(state, onGoal, Modifier.width(if (wide) 300.dp else 262.dp))
                    Exercises(state, onOpen, Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                    Diary(state, onGoal, Modifier.fillMaxWidth())
                    Exercises(state, onOpen, Modifier.fillMaxWidth())
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun Diary(state: PracticeUiState, onGoal: (Int) -> Unit, modifier: Modifier) {
    val colors = LocalPerdeColors.current
    val summary = state.summary
    val minutes = (summary.todaySeconds / 60).toInt()
    val part = summary.todaySeconds / (state.goalMinutes * 60f)
    val filled = remember { Animatable(if (state.calm) part.coerceAtMost(1f) else 0f) }
    LaunchedEffect(part) { filled.animateTo(part.coerceAtMost(1f), spring(0.75f, Spring.StiffnessVeryLow)) }
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            val description = stringResource(R.string.today_of_goal, minutes, state.goalMinutes)
            Box(
                Modifier
                    .size(118.dp)
                    .semantics(mergeDescendants = true) { contentDescription = description }
                    .drawBehind {
                        val stroke = 11.dp.toPx()
                        val corner = Offset(stroke / 2, stroke / 2)
                        val ring = Size(size.width - stroke, size.height - stroke)
                        drawArc(colors.panelLine, 0f, 360f, false, corner, ring, style = Stroke(stroke))
                        if (filled.value > 0.002f) {
                            drawArc(colors.accent, -90f, 360f * filled.value, false, corner, ring, style = Stroke(stroke, cap = StrokeCap.Round))
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$minutes", style = TextStyle(fontFamily = TitleFace, fontSize = 38.sp, color = colors.text))
                    Text(stringResource(R.string.minutes_today), style = MaterialTheme.typography.labelMedium, color = colors.textMuted)
                }
            }
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(CoreR.drawable.ic_practice),
                        null,
                        Modifier.size(26.dp),
                        tint = if (summary.streak > 0) Color(0xFFFF8A3D) else colors.textMuted,
                    )
                    Text(
                        "${summary.streak}",
                        style = TextStyle(fontFamily = TitleFace, fontSize = 30.sp, color = colors.text),
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
                Text(
                    pluralStringResource(R.plurals.days_in_a_row, summary.streak, summary.streak),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textMuted,
                )
                Text(
                    stringResource(R.string.total_time, summary.totalSeconds / 3600f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textMuted,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Days(state)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.daily_goal), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Stepper(
                value = stringResource(R.string.minutes, state.goalMinutes),
                onMinus = { onGoal(state.goalMinutes - 5) },
                onPlus = { onGoal(state.goalMinutes + 5) },
                minus = CoreR.drawable.ic_minus,
                plus = CoreR.drawable.ic_plus,
                minusLabel = stringResource(R.string.goal_less),
                plusLabel = stringResource(R.string.goal_more),
            )
        }
    }
}

/** The last two weeks as bars, with a line where the goal is. */
@Composable
private fun Days(state: PracticeUiState) {
    val colors = LocalPerdeColors.current
    val minutes = state.summary.minutes
    val most = maxOf(state.goalMinutes * 1.25f, minutes.max().toFloat())
    val names = remember { DateFormatSymbols.getInstance().shortWeekdays }
    val description = stringResource(R.string.last_days, minutes.sum())
    Column(Modifier.semantics(mergeDescendants = true) { contentDescription = description }) {
        Spacer(
            Modifier.fillMaxWidth().height(64.dp).drawBehind {
                val step = size.width / minutes.size
                val goal = size.height * (1f - state.goalMinutes / most)
                drawLine(colors.textMuted.copy(alpha = 0.5f), Offset(0f, goal), Offset(size.width, goal), 1.dp.toPx())
                minutes.forEachIndexed { i, m ->
                    val h = maxOf(3.dp.toPx(), size.height * m / most)
                    drawRoundRect(
                        when {
                            m >= state.goalMinutes -> colors.accent
                            m > 0 -> colors.accent.copy(alpha = 0.55f)
                            else -> colors.panelLine
                        },
                        Offset(i * step + step * 0.16f, size.height - h),
                        Size(step * 0.68f, h),
                        CornerRadius(3.dp.toPx()),
                    )
                }
            },
        )
        Row(Modifier.padding(top = 3.dp)) {
            for (i in minutes.indices) {
                val day = state.today - minutes.size + 1 + i
                Text(
                    names[PracticeDiary.toCalendarDay(day)].take(1).uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (i == minutes.lastIndex) colors.text else colors.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun Exercises(state: PracticeUiState, onOpen: (Exercise) -> Unit, modifier: Modifier) {
    Column(modifier) {
        Text(
            stringResource(R.string.exercises),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() }.padding(bottom = 4.dp),
        )
        for ((i, exercise) in Exercise.entries.withIndex()) {
            ExerciseRow(exercise, state.stars[exercise] ?: 0, i, !state.calm) { onOpen(exercise) }
        }
    }
}

@Composable
private fun ExerciseRow(exercise: Exercise, stars: Int, order: Int, moving: Boolean, onOpen: () -> Unit) {
    val colors = LocalPerdeColors.current
    val source = remember { MutableInteractionSource() }
    val arrive = remember { Animatable(if (moving) 0f else 1f) }
    LaunchedEffect(Unit) { arrive.animateTo(1f, spring(0.8f, 420f / (1 + order))) }
    Row(
        Modifier
            .graphicsLayer {
                alpha = arrive.value.coerceIn(0f, 1f)
                translationX = (1f - arrive.value) * 60.dp.toPx()
            }
            .fillMaxWidth()
            .springy(source)
            .clip(RoundedCornerShape(14.dp))
            .clickable(source, null, role = Role.Button, onClick = onOpen)
            .heightIn(min = 60.dp)
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(46.dp).background(colors.accent.copy(alpha = 0.16f), RoundedCornerShape(13.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(exercise.icon), null, Modifier.size(if (exercise == Exercise.Reading) 34.dp else 25.dp), tint = colors.accent)
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(stringResource(exercise.title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(exercise.hint), style = MaterialTheme.typography.bodyMedium, color = colors.textMuted)
        }
        Stars(stars, 18)
    }
}
