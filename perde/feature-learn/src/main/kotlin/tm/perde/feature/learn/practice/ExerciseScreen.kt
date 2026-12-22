package tm.perde.feature.learn.practice

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import tm.perde.core.audio.PianoAudio
import tm.perde.core.audio.PlayerListener
import tm.perde.core.midi.NoteNaming
import tm.perde.core.midi.NoteSink
import tm.perde.core.midi.PianoRange
import tm.perde.core.midi.library.BestScore
import tm.perde.core.midi.library.MusicLibrary
import tm.perde.core.midi.octaveOf
import tm.perde.core.midi.pitchName
import tm.perde.core.ui.R as CoreR
import tm.perde.core.ui.components.Choice
import tm.perde.core.ui.components.Pill
import tm.perde.core.ui.components.RailIcon
import tm.perde.core.ui.keyboard.KeyboardViewport
import tm.perde.core.ui.keyboard.PianoKeyboard
import tm.perde.core.ui.preferences.PlayerPreferences
import tm.perde.core.ui.preferences.PreferencesRepository
import tm.perde.core.ui.stage.NoteColor
import tm.perde.core.ui.stage.Stage
import tm.perde.core.ui.stage.StageLoop
import tm.perde.core.ui.stage.StageState
import tm.perde.core.ui.theme.LocalPerdeColors
import tm.perde.core.ui.theme.TitleFace
import tm.perde.feature.learn.R
import tm.perde.feature.learn.Stars

@Serializable
data class ExerciseRoute(val exercise: String)

enum class ExercisePhase { Setup, Listening, Answering, Right, Wrong, Finished }

data class ExerciseUiState(
    val exercise: Exercise,
    val phase: ExercisePhase = ExercisePhase.Setup,
    val level: Int = 1,
    val round: Int = 0,
    val score: Int = 0,
    val question: Question? = null,
    /** What the player answered, to show it next to the right answer. */
    val given: Int? = null,
    /** How much of a melody has been repeated. */
    val position: Int = 0,
    val stars: Int = 0,
    val newBest: Boolean = false,
)

@HiltViewModel
class ExerciseViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val audio: PianoAudio,
    private val library: MusicLibrary,
    repository: PreferencesRepository,
) : ViewModel() {
    private val exercise = handle.toRoute<ExerciseRoute>().exercise.let { name ->
        Exercise.entries.firstOrNull { it.name == name } ?: Exercise.Echo
    }
    val preferences: StateFlow<PlayerPreferences> = repository.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, PlayerPreferences())
    val stage = StageState()
    val notes: NoteSink = audio

    var ui by mutableStateOf(ExerciseUiState(exercise))
        private set
    var quiz = Quiz(exercise, 1)
        private set

    private var playing: Job? = null
    private val pressed = HashSet<Int>()

    private val listener = object : PlayerListener {
        override fun onNoteOn(note: Int, velocity: Float, timeNanos: Long) {
            if (pressed.add(note)) stage.noteOn(note, velocity)
            if (exercise.onKeys) answer(note)
        }

        override fun onNoteOff(note: Int, timeNanos: Long) {
            if (pressed.remove(note)) stage.noteOff(note)
        }
    }

    init {
        audio.addListener(listener)
        // What is heard must be what is on the keys.
        audio.setTranspose(0)
    }

    fun setLevel(level: Int) {
        quiz = Quiz(exercise, level)
        ui = ExerciseUiState(exercise, level = level)
    }

    fun start() {
        quiz = Quiz(exercise, ui.level)
        ask()
    }

    private fun ask() {
        stage.hint.fill(0)
        ui = ui.copy(
            phase = ExercisePhase.Answering, round = quiz.round, score = quiz.score, question = quiz.question,
            given = null, position = 0, newBest = false,
        )
        if (quiz.question.written == null) listen(first = true)
    }

    /** Plays the question; the melody of the memory game lights up its keys as well. */
    fun listen(first: Boolean = false) {
        val question = ui.question ?: return
        // After a right answer the next question is already on its way.
        if (ui.phase == ExercisePhase.Listening || ui.phase == ExercisePhase.Right || question.sound.isEmpty()) return
        val after = ui.phase
        // While a melody plays, keys do not count; everywhere else the player may answer at once.
        val memory = exercise == Exercise.Echo
        if (memory) ui = ui.copy(phase = ExercisePhase.Listening)
        val shown = memory || after == ExercisePhase.Wrong
        playing?.cancel()
        audio.stopSong()
        playing = viewModelScope.launch {
            val lit = ArrayList<Int>()
            try {
                delay(if (first) 450 else 80)
                val each = when {
                    memory -> maxOf(300L, 560L - 16L * question.sound.size)
                    question.sound.first().size > 1 && question.sound.size > 1 -> 520L
                    else -> 760L
                }
                for (strike in question.sound) {
                    val now = System.nanoTime()
                    for (note in strike) {
                        audio.scheduleNoteOn(note, 0.62f, now)
                        audio.scheduleNoteOff(note, now + (each * 1_150_000))
                        if (shown) {
                            stage.noteOn(note, 0.6f, NoteColor.LEFT)
                            lit += note
                        }
                    }
                    delay(each - 40)
                    lit.forEach(stage::noteOff)
                    lit.clear()
                    delay(40)
                }
            } finally {
                lit.forEach(stage::noteOff)
            }
            if (memory && ui.phase == ExercisePhase.Listening) ui = ui.copy(phase = after)
        }
    }

    fun answer(value: Int) {
        if (ui.phase != ExercisePhase.Answering) return
        when (quiz.answer(value)) {
            Quiz.Verdict.GoOn -> ui = ui.copy(position = quiz.position)
            Quiz.Verdict.Right -> {
                if (exercise.onKeys) stage.celebrate(value) else quiz.question.sound.first().forEach(stage::celebrate)
                ui = ui.copy(phase = ExercisePhase.Right, given = value, score = quiz.score, position = quiz.position)
                playing?.cancel()
                playing = viewModelScope.launch {
                    delay(if (exercise == Exercise.Echo) 750 else 1_050)
                    next()
                }
            }
            Quiz.Verdict.Wrong -> {
                val right = if (exercise == Exercise.Echo) quiz.question.sound[quiz.position].single() else quiz.question.answer
                if (exercise.onKeys) {
                    stage.hint[right - PianoRange.FIRST] = NoteColor.RIGHT
                    stage.wake()
                }
                ui = ui.copy(phase = ExercisePhase.Wrong, given = value)
                // Hearing it again while its keys light up is how one learns it.
                if (!exercise.onKeys) listen(first = true)
            }
        }
    }

    fun next() {
        if (ui.phase != ExercisePhase.Right && ui.phase != ExercisePhase.Wrong) return
        playing?.cancel()
        quiz.advance()
        if (!quiz.finished) {
            ask()
            return
        }
        stage.hint.fill(0)
        val score = quiz.score
        val stars = quiz.stars
        ui = ui.copy(phase = ExercisePhase.Finished, score = score, stars = stars)
        if (score == 0) return
        viewModelScope.launch {
            val best = library.record(BestScore(exercise.scoreId(ui.level), score, stars, score * 100 / Quiz.ROUNDS))
            ui = ui.copy(newBest = best)
        }
    }

    fun hush() {
        playing?.cancel()
        audio.stopSong()
        stage.releaseAll()
        pressed.clear()
        // A melody that was cut off is asked again from the start.
        if (ui.phase == ExercisePhase.Listening) ui = ui.copy(phase = ExercisePhase.Answering)
        if (ui.phase == ExercisePhase.Right) next()
    }

    fun loudness() = audio.loudness()

    override fun onCleared() {
        playing?.cancel()
        audio.stopSong()
        audio.removeListener(listener)
        audio.setTranspose(preferences.value.transpose)
    }
}

internal class ExerciseActions(
    val leave: () -> Unit = {},
    val setLevel: (Int) -> Unit = {},
    val start: () -> Unit = {},
    val listen: () -> Unit = {},
    val answer: (Int) -> Unit = {},
    val next: () -> Unit = {},
)

@Composable
fun ExerciseScreen(onLeave: () -> Unit, viewModel: ExerciseViewModel = hiltViewModel()) {
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    LifecycleStartEffect(viewModel) { onStopOrDispose { viewModel.hush() } }
    StageLoop(viewModel.stage, viewModel::loudness)
    LaunchedEffect(preferences.reduceMotion) { viewModel.stage.calm = preferences.reduceMotion }
    ExerciseContent(
        viewModel.ui,
        viewModel.stage,
        viewModel.quiz.keys,
        viewModel.notes,
        preferences,
        remember(viewModel, onLeave) {
            ExerciseActions(
                onLeave, viewModel::setLevel, viewModel::start, { viewModel.listen() }, viewModel::answer, viewModel::next,
            )
        },
    )
}

@Composable
internal fun ExerciseContent(
    ui: ExerciseUiState,
    stage: StageState,
    keys: List<Int>,
    notes: NoteSink,
    preferences: PlayerPreferences,
    actions: ExerciseActions,
) {
    val colors = LocalPerdeColors.current
    BackHandler(onBack = actions.leave)
    val naming = preferences.naming
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(colors.lacquer)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
    ) {
        val atLeast = (maxWidth / 64.dp).coerceIn(8f, 22f)
        // Between two runs the sheet needs the room, while playing the keys do.
        val resting = ui.phase == ExercisePhase.Setup || ui.phase == ExercisePhase.Finished
        val keyLength by animateDpAsState(
            minOf(maxHeight * if (resting) 0.24f else if (ui.exercise.onKeys) 0.44f else 0.30f, 280.dp),
            spring(0.85f, Spring.StiffnessMediumLow),
            label = "keys",
        )
        val viewport = remember { KeyboardViewport(23f, atLeast) }
        LaunchedEffect(keys, atLeast) { viewport.fit(keys.first(), keys.last(), atLeast) }
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Stage(stage, viewport, Modifier.fillMaxSize())
                Column(
                    Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    TopBar(ui, actions)
                    Box(
                        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        AnimatedContent(
                            resting,
                            transitionSpec = {
                                (fadeIn() + scaleIn(spring(0.7f, Spring.StiffnessMediumLow), 0.94f) togetherWith fadeOut())
                                    .using(SizeTransform(clip = false))
                            },
                            contentAlignment = Alignment.Center,
                            label = "phase",
                        ) { sheet ->
                            when {
                                !sheet -> Asking(ui, naming, actions)
                                ui.phase == ExercisePhase.Finished -> Result(ui, actions)
                                else -> Setup(ui, actions)
                            }
                        }
                    }
                }
            }
            PianoKeyboard(
                notes = notes,
                stage = stage,
                viewport = viewport,
                naming = naming,
                touchCurve = preferences.touchCurve,
                description = stringResource(R.string.keyboard),
                modifier = Modifier.fillMaxWidth().height(keyLength),
            )
        }
    }
}

@Composable
private fun TopBar(ui: ExerciseUiState, actions: ExerciseActions) {
    val colors = LocalPerdeColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(colors.lacquer.copy(alpha = 0.75f), Color.Transparent)))
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RailIcon(CoreR.drawable.ic_back, stringResource(R.string.back), actions.leave)
        Text(
            stringResource(ui.exercise.title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp).semantics { heading() },
        )
        if (ui.phase == ExercisePhase.Setup || ui.phase == ExercisePhase.Finished) return@Row
        if (ui.exercise == Exercise.Echo) {
            Text(
                stringResource(R.string.melody_length, ui.question?.sound?.size ?: 0),
                style = MaterialTheme.typography.labelLarge,
                color = colors.text,
                modifier = Modifier.padding(end = 12.dp),
            )
        } else {
            val description = stringResource(R.string.round_of, ui.round + 1, Quiz.ROUNDS)
            Spacer(
                Modifier
                    .padding(end = 12.dp)
                    .size(width = 150.dp, height = 12.dp)
                    .semantics { contentDescription = description }
                    .drawBehind {
                        val step = size.width / Quiz.ROUNDS
                        for (i in 0 until Quiz.ROUNDS) {
                            val at = Offset(step * (i + 0.5f), size.height / 2)
                            drawCircle(
                                when {
                                    i < ui.round -> colors.accent
                                    i == ui.round -> colors.text
                                    else -> colors.text.copy(alpha = 0.3f)
                                },
                                if (i == ui.round) 5.dp.toPx() else 3.5.dp.toPx(),
                                at,
                            )
                        }
                    },
            )
        }
    }
}

/** A dark sheet that keeps text readable over any scene. */
@Composable
private fun Sheet(content: @Composable () -> Unit) {
    val colors = LocalPerdeColors.current
    Column(
        Modifier
            .background(colors.panel.copy(alpha = 0.93f), RoundedCornerShape(18.dp))
            .padding(horizontal = 22.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) { content() }
}

@Composable
private fun Setup(ui: ExerciseUiState, actions: ExerciseActions) {
    val colors = LocalPerdeColors.current
    Sheet {
        Text(
            stringResource(ui.exercise.hint),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.text,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 420.dp),
        )
        Box(Modifier.widthIn(max = 420.dp)) {
            Choice(
                listOf(1, 2, 3),
                ui.level,
                label = {
                    stringResource(
                        when (it) {
                            1 -> R.string.level_easy
                            2 -> R.string.level_medium
                            else -> R.string.level_hard
                        },
                    )
                },
                onSelect = actions.setLevel,
            )
        }
        Pill(stringResource(R.string.start), actions.start, icon = CoreR.drawable.ic_play, strong = true)
    }
}

@Composable
private fun Result(ui: ExerciseUiState, actions: ExerciseActions) {
    val colors = LocalPerdeColors.current
    val pop = remember { Animatable(0.4f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(0.4f, Spring.StiffnessLow)) }
    Sheet {
        Stars(
            ui.stars, 40,
            Modifier.graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
            },
        )
        Text(
            if (ui.exercise == Exercise.Echo) stringResource(R.string.melody_result, ui.score) else stringResource(R.string.quiz_result, ui.score, Quiz.ROUNDS),
            style = MaterialTheme.typography.titleMedium,
            color = colors.text,
        )
        if (ui.newBest) Text(stringResource(R.string.new_best), style = MaterialTheme.typography.bodyLarge, color = colors.accent)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill(stringResource(R.string.other_exercise), actions.leave)
            Pill(stringResource(R.string.again), actions.start, strong = true)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Asking(ui: ExerciseUiState, naming: NoteNaming, actions: ExerciseActions) {
    val question = ui.question ?: return
    val over = ui.phase == ExercisePhase.Right || ui.phase == ExercisePhase.Wrong
    if (question.written != null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Staff(question.written, Modifier.size(width = 230.dp, height = 132.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Verdict(ui, naming)
                if (ui.phase == ExercisePhase.Wrong) Pill(stringResource(R.string.next), actions.next, strong = true)
            }
        }
        return
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (question.options.isNotEmpty()) {
            FlowRow(
                Modifier.widthIn(max = 720.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (option in question.options) {
                    Option(optionName(ui.exercise, option), option, question.answer, ui.given, over) { actions.answer(option) }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (ui.exercise != Exercise.Echo || ui.phase == ExercisePhase.Answering && ui.position == 0) {
                Pill(stringResource(R.string.listen_again), actions.listen, icon = CoreR.drawable.ic_repeat)
            }
            Verdict(ui, naming)
            if (ui.phase == ExercisePhase.Wrong) Pill(stringResource(R.string.next), actions.next, strong = true)
        }
    }
}

/** Right and wrong are told apart by a mark as well as by color. */
@Composable
private fun Option(name: String, value: Int, answer: Int, given: Int?, over: Boolean, onClick: () -> Unit) {
    val mark = when {
        !over -> ""
        value == answer -> "✓ "
        value == given -> "✗ "
        else -> ""
    }
    Pill(mark + name, onClick, strong = over && value == answer, enabled = !over || value == answer || value == given)
}

@Composable
private fun Verdict(ui: ExerciseUiState, naming: NoteNaming) {
    val colors = LocalPerdeColors.current
    val names = if (naming == NoteNaming.Off) NoteNaming.Letters else naming
    val text = when (ui.phase) {
        ExercisePhase.Listening -> stringResource(R.string.listen_well)
        ExercisePhase.Right -> stringResource(R.string.right)
        ExercisePhase.Wrong -> if (ui.exercise.onKeys && ui.exercise != Exercise.Echo) {
            val answer = ui.question?.answer ?: 60
            stringResource(R.string.wrong_it_was, pitchName(answer, names) + octaveOf(answer))
        } else {
            stringResource(R.string.wrong)
        }
        else -> stringResource(
            when (ui.exercise) {
                Exercise.Echo -> R.string.your_turn
                Exercise.Reading, Exercise.FindNote -> R.string.press_the_key
                Exercise.Intervals -> R.string.which_interval
                Exercise.Chords -> R.string.which_chord
            },
        )
    }
    Text(
        text,
        style = TextStyle(fontFamily = TitleFace, fontSize = 22.sp, color = if (ui.phase == ExercisePhase.Right) colors.accent else colors.text),
        modifier = Modifier
            .background(colors.panel.copy(alpha = 0.86f), RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun optionName(exercise: Exercise, option: Int): String = stringResource(
    if (exercise == Exercise.Intervals) {
        when (option) {
            1 -> R.string.interval_1
            2 -> R.string.interval_2
            3 -> R.string.interval_3
            4 -> R.string.interval_4
            5 -> R.string.interval_5
            6 -> R.string.interval_6
            7 -> R.string.interval_7
            8 -> R.string.interval_8
            9 -> R.string.interval_9
            10 -> R.string.interval_10
            11 -> R.string.interval_11
            else -> R.string.interval_12
        }
    } else {
        when (ChordKind.entries[option]) {
            ChordKind.Major -> R.string.chord_major
            ChordKind.Minor -> R.string.chord_minor
            ChordKind.Diminished -> R.string.chord_diminished
            ChordKind.Augmented -> R.string.chord_augmented
            ChordKind.Seventh -> R.string.chord_seventh
            ChordKind.MajorSeventh -> R.string.chord_major_seventh
            ChordKind.MinorSeventh -> R.string.chord_minor_seventh
            ChordKind.Fourth -> R.string.chord_fourth
        }
    },
)

/** One whole note on five lines, on paper whatever the theme. */
@Composable
internal fun Staff(note: Int, modifier: Modifier = Modifier) {
    val treble = painterResource(CoreR.drawable.clef_treble)
    val bass = painterResource(CoreR.drawable.clef_bass)
    val sharp = painterResource(CoreR.drawable.sharp)
    val description = stringResource(R.string.written_note)
    val ink = Color(0xFF241C18)
    val drop = remember(note) { Animatable(-1f) }
    LaunchedEffect(note) { drop.animateTo(0f, spring(0.6f, Spring.StiffnessMediumLow)) }
    Spacer(
        modifier
            .semantics { contentDescription = description }
            .background(Color(0xFFFBF5E6), RoundedCornerShape(12.dp))
            .drawBehind {
                val written = Written.of(note)
                val space = size.height / 9.2f
                val middle = size.height / 2
                val left = space * 1.1f
                val right = size.width - space * 1.1f
                val thin = maxOf(1f, space * 0.11f)
                fun y(step: Int) = middle - step * space / 2
                for (line in -4..4 step 2) drawLine(ink, Offset(left, y(line)), Offset(right, y(line)), thin)

                // The drawings are measured in tenths of a space; the clefs name G4 and F3.
                fun put(painter: Painter, width: Float, height: Float, x: Float, top: Float) =
                    translate(x, top) {
                        with(painter) { draw(Size(width * space / 10, height * space / 10), colorFilter = ColorFilter.tint(ink)) }
                    }
                if (written.treble) {
                    put(treble, 26.84f, 70.24f, left + space * 0.4f, y(-2) - 43.92f * space / 10)
                } else {
                    put(bass, 27.56f, 35.88f, left + space * 0.4f, y(2) - 10.48f * space / 10)
                }
                val x = left + (right - left) * 0.64f
                val at = y(written.step) + drop.value * space * 2.5f
                val w = space * 1.55f
                for (ledger in written.ledgers) {
                    drawLine(ink, Offset(x - w * 0.95f, y(ledger)), Offset(x + w * 0.95f, y(ledger)), thin * 1.3f, StrokeCap.Round)
                }
                if (written.sharp) put(sharp, 9.96f, 27.92f, x - w * 0.62f - space * 1.35f, at - 14f * space / 10)
                rotate(-14f, Offset(x, at)) {
                    drawOval(ink, Offset(x - w / 2, at - space * 0.5f), Size(w, space))
                    drawOval(Color(0xFFFBF5E6), Offset(x - w * 0.24f, at - space * 0.33f), Size(w * 0.48f, space * 0.66f))
                }
            },
    )
}
