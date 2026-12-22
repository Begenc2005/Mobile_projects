package tm.perde.feature.learn.game

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import tm.perde.core.midi.NoteSink
import tm.perde.core.ui.R as CoreR
import tm.perde.core.ui.components.Choice
import tm.perde.core.ui.components.LabeledSlider
import tm.perde.core.ui.components.Pill
import tm.perde.core.ui.components.RailIcon
import tm.perde.core.ui.keyboard.KeyboardViewport
import tm.perde.core.ui.keyboard.PianoKeyboard
import tm.perde.core.ui.preferences.PlayerPreferences
import tm.perde.core.ui.stage.Stage
import tm.perde.core.ui.stage.StageLoop
import tm.perde.core.ui.stage.StageState
import tm.perde.core.ui.theme.BodoniModa
import tm.perde.core.ui.theme.LocalPerdeColors
import tm.perde.feature.learn.R

class GameActions(
    val leave: () -> Unit = {},
    val change: (GameSetup) -> Unit = {},
    val start: () -> Unit = {},
    val restart: () -> Unit = {},
    val pause: () -> Unit = {},
    val resume: () -> Unit = {},
    val backToSetup: () -> Unit = {},
    val seek: (Float) -> Unit = {},
    val toggleLoop: () -> Unit = {},
)

@Composable
fun GameScreen(onLeave: () -> Unit, viewModel: GameViewModel = hiltViewModel()) {
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    LifecycleStartEffect(viewModel) { onStopOrDispose { viewModel.pause() } }
    StageLoop(viewModel.stage, viewModel::loudness, viewModel::frame)
    LaunchedEffect(preferences.reduceMotion) { viewModel.stage.calm = preferences.reduceMotion }
    GameContent(
        ui = viewModel.ui,
        stage = viewModel.stage,
        player = viewModel.player,
        range = viewModel::range,
        notes = viewModel.notes,
        preferences = preferences,
        actions = remember(viewModel, onLeave) {
            GameActions(
                onLeave, viewModel::change, viewModel::start, viewModel::restart, viewModel::pause,
                viewModel::resume, viewModel::backToSetup, viewModel::seek, viewModel::toggleLoop,
            )
        },
    )
}

@Composable
internal fun GameContent(
    ui: GameUiState,
    stage: StageState,
    player: SongPlayer?,
    range: () -> IntRange?,
    notes: NoteSink,
    preferences: PlayerPreferences,
    actions: GameActions,
) {
    val colors = LocalPerdeColors.current
    BackHandler {
        when (ui.phase) {
            Phase.Running -> actions.pause()
            Phase.Paused, Phase.Finished -> actions.backToSetup()
            else -> actions.leave()
        }
    }
    Box(Modifier.fillMaxSize().background(colors.lacquer)) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
        ) {
            val atLeast = (maxWidth / 64.dp).coerceIn(8f, 22f)
            val keyLength = minOf(maxHeight * 0.42f, 300.dp)
            val viewport = remember { KeyboardViewport(23f, atLeast) }
            // Frame the notes the player needs, anew whenever song or hands change.
            LaunchedEffect(player) { range()?.let { viewport.fit(it.first, it.last, atLeast) } }
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    Stage(stage, viewport, Modifier.fillMaxSize(), falling = player)
                    TopBar(ui, stage, player, actions)
                    FeedbackText(ui.feedback, Modifier.align(Alignment.Center))
                    if (ui.combo >= 5 && ui.phase == Phase.Running) {
                        Combo(ui, Modifier.align(Alignment.CenterEnd).padding(end = 20.dp))
                    }
                }
                PianoKeyboard(
                    notes = notes,
                    stage = stage,
                    viewport = viewport,
                    naming = preferences.naming,
                    touchCurve = preferences.touchCurve,
                    description = stringResource(R.string.keyboard),
                    modifier = Modifier.fillMaxWidth().height(keyLength),
                )
            }
        }
        Overlay(ui.phase == Phase.Setup || ui.phase == Phase.Missing) {
            if (ui.phase == Phase.Missing) Missing(actions) else Setup(ui, actions)
        }
        Overlay(ui.phase == Phase.Paused) { Paused(ui, actions) }
        Overlay(ui.phase == Phase.Finished) { ui.result?.let { Result(ui, it, actions) } }
    }
}

@Composable
private fun TopBar(ui: GameUiState, stage: StageState, player: SongPlayer?, actions: GameActions) {
    val colors = LocalPerdeColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (ui.phase == Phase.Running) {
            RailIcon(CoreR.drawable.ic_pause, stringResource(R.string.pause), actions.pause)
        } else {
            RailIcon(CoreR.drawable.ic_back, stringResource(R.string.back), actions.leave)
        }
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Text(
                ui.title,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            SongProgress(ui, stage, player, actions.seek)
        }
        if (ui.phase == Phase.Running) {
            RailIcon(
                CoreR.drawable.ic_repeat,
                stringResource(
                    when {
                        ui.looping -> R.string.loop_clear
                        ui.loopStart != null -> R.string.loop_end
                        else -> R.string.loop_start
                    },
                ),
                actions.toggleLoop,
                active = ui.looping,
                tint = if (ui.loopStart != null) colors.accent else null,
            )
        }
        if (ui.setup.mode != GameMode.Watch) {
            Text(
                "%,d".format(ui.score),
                style = TextStyle(fontFamily = BodoniModa, fontSize = 26.sp, color = colors.text),
                textAlign = TextAlign.End,
                modifier = Modifier.widthIn(min = 84.dp).padding(horizontal = 10.dp),
            )
        }
    }
}

@Composable
private fun SongProgress(ui: GameUiState, stage: StageState, player: SongPlayer?, onSeek: (Float) -> Unit) {
    val colors = LocalPerdeColors.current
    val label = stringResource(R.string.progress)
    Spacer(
        Modifier
            .fillMaxWidth()
            .height(18.dp)
            .semantics { contentDescription = label }
            .pointerInput(player) { detectTapGestures { onSeek(it.x / size.width) } }
            .drawBehind {
                stage.frame
                val h = 4.dp.toPx()
                val y = (size.height - h) / 2
                val radius = CornerRadius(h / 2)
                drawRoundRect(colors.text.copy(alpha = 0.22f), Offset(0f, y), Size(size.width, h), radius)
                val length = player?.session?.song?.duration?.toFloat() ?: return@drawBehind
                fun x(time: Long) = (time / length).coerceIn(0f, 1f) * size.width
                val from = ui.loopStart
                if (from != null) {
                    val to = player.loop?.last ?: player.songTime
                    drawRect(
                        colors.accent.copy(alpha = 0.35f),
                        Offset(x(from), 0f),
                        Size(maxOf(2f, x(to) - x(from)), size.height),
                    )
                }
                drawRoundRect(colors.accent, Offset(0f, y), Size(x(player.songTime), h), radius)
            },
    )
}

@Composable
private fun FeedbackText(feedback: Feedback?, modifier: Modifier) {
    if (feedback == null) return
    val colors = LocalPerdeColors.current
    val rise = remember(feedback.serial) { Animatable(0f) }
    LaunchedEffect(feedback.serial) { rise.animateTo(1f, tween(620)) }
    val (text, color) = when (feedback.judgement) {
        Judgement.Perfect -> R.string.perfect to colors.accent
        Judgement.Good -> R.string.good to colors.text
        Judgement.Early -> R.string.early to colors.leftHand
        Judgement.Late -> R.string.late to colors.rightHand
        Judgement.Miss -> R.string.miss to colors.textMuted
    }
    Text(
        stringResource(text),
        style = TextStyle(fontFamily = BodoniModa, fontSize = 34.sp, color = color),
        modifier = modifier.graphicsLayer {
            alpha = (2.2f * (1f - rise.value)).coerceIn(0f, 1f)
            translationY = -26.dp.toPx() * rise.value
            val pop = 1f + 0.25f * (1f - (rise.value * 6f).coerceAtMost(1f))
            scaleX = pop
            scaleY = pop
        },
    )
}

@Composable
private fun Combo(ui: GameUiState, modifier: Modifier) {
    val colors = LocalPerdeColors.current
    Column(modifier, horizontalAlignment = Alignment.End) {
        Text(
            stringResource(R.string.combo, ui.combo),
            style = TextStyle(fontFamily = BodoniModa, fontSize = 24.sp, color = colors.text),
        )
        if (ui.multiplier > 1) {
            Text("×${ui.multiplier}", style = MaterialTheme.typography.titleMedium, color = colors.accent)
        }
    }
}

@Composable
private fun Overlay(visible: Boolean, content: @Composable () -> Unit) {
    val colors = LocalPerdeColors.current
    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (colors.light) 0.25f else 0.55f))
                // Nothing behind an overlay may be played by accident.
                .pointerInput(Unit) { detectTapGestures { } }
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .background(colors.panel, RoundedCornerShape(18.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) { content() }
        }
    }
}

@Composable
private fun Setup(ui: GameUiState, actions: GameActions) {
    val colors = LocalPerdeColors.current
    val setup = ui.setup
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        RailIcon(CoreR.drawable.ic_back, stringResource(R.string.back), actions.leave)
        Text(
            ui.title,
            style = MaterialTheme.typography.headlineMedium.copy(fontSize = 25.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        Pill(stringResource(R.string.start), actions.start, icon = CoreR.drawable.ic_play, strong = true)
    }
    Spacer(Modifier.height(10.dp))
    Choice(
        GameMode.entries,
        setup.mode,
        label = {
            stringResource(
                when (it) {
                    GameMode.Learn -> R.string.mode_learn
                    GameMode.Play -> R.string.mode_play
                    GameMode.Watch -> R.string.mode_watch
                },
            )
        },
        onSelect = { actions.change(setup.copy(mode = it)) },
    )
    Text(
        stringResource(
            when (setup.mode) {
                GameMode.Learn -> R.string.mode_learn_hint
                GameMode.Play -> R.string.mode_play_hint
                GameMode.Watch -> R.string.mode_watch_hint
            },
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = colors.textMuted,
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp),
    )
    if (ui.twoHands && setup.mode != GameMode.Watch) {
        Choice(
            listOf(HandChoice.Left, HandChoice.Both, HandChoice.Right),
            setup.hands,
            label = {
                stringResource(
                    when (it) {
                        HandChoice.Left -> R.string.left_hand
                        HandChoice.Both -> R.string.both_hands
                        HandChoice.Right -> R.string.right_hand
                    },
                )
            },
            onSelect = { actions.change(setup.copy(hands = it)) },
        )
    }
    LabeledSlider(
        title = stringResource(R.string.speed),
        value = setup.speed,
        range = 0.25f..1.5f,
        format = { stringResource(R.string.percent, steps(it)) },
        onChange = { },
        onDone = { actions.change(setup.copy(speed = steps(it) / 100f)) },
    )
}

/** Speeds in steps of five percent. */
private fun steps(speed: Float) = Math.round(speed * 20) * 5

@Composable
private fun Paused(ui: GameUiState, actions: GameActions) {
    Text(stringResource(R.string.paused), style = MaterialTheme.typography.headlineMedium)
    Text(
        ui.title,
        style = MaterialTheme.typography.bodyMedium,
        color = LocalPerdeColors.current.textMuted,
        modifier = Modifier.padding(bottom = 16.dp),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Pill(stringResource(R.string.settings_back), actions.backToSetup)
        Pill(stringResource(R.string.restart), actions.restart)
        Pill(stringResource(R.string.go_on), actions.resume, icon = CoreR.drawable.ic_play, strong = true)
    }
}

@Composable
private fun Missing(actions: GameActions) {
    Text(
        stringResource(R.string.song_missing),
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(bottom = 14.dp),
    )
    Pill(stringResource(R.string.back), actions.leave, strong = true)
}

@Composable
private fun Result(ui: GameUiState, result: GameResult, actions: GameActions) {
    val colors = LocalPerdeColors.current
    Row(
        Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) { for (i in 0 until 3) BigStar(i, i < result.stars) }
    Text(
        "%,d".format(result.score),
        style = TextStyle(fontFamily = BodoniModa, fontSize = 42.sp, color = colors.text),
    )
    Text(
        if (ui.newBest) stringResource(R.string.new_best) else ui.title,
        style = MaterialTheme.typography.labelLarge,
        color = if (ui.newBest) colors.accent else colors.textMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    Row(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        Figure(stringResource(R.string.percent, result.accuracy), stringResource(R.string.accuracy))
        Figure(result.bestCombo.toString(), stringResource(R.string.best_combo))
        if (ui.setup.mode == GameMode.Play) {
            Figure(result.perfect.toString(), stringResource(R.string.perfect))
            Figure(result.missed.toString(), stringResource(R.string.missed))
        } else {
            Figure(result.wrong.toString(), stringResource(R.string.wrong_keys))
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Pill(stringResource(R.string.other_song), actions.leave)
        Pill(stringResource(R.string.settings_back), actions.backToSetup)
        Pill(stringResource(R.string.again), actions.restart, icon = CoreR.drawable.ic_repeat, strong = true)
    }
}

/** Stars land one after the other, with a little bounce. */
@Composable
private fun BigStar(index: Int, earned: Boolean) {
    val colors = LocalPerdeColors.current
    val scale = remember { Animatable(if (earned) 0f else 1f) }
    LaunchedEffect(earned) {
        if (earned) {
            delay(220L + 260L * index)
            scale.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow))
        }
    }
    Icon(
        painterResource(CoreR.drawable.ic_star),
        contentDescription = null,
        tint = if (earned) colors.accent else colors.panelLine,
        modifier = Modifier.size(54.dp).graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
            rotationZ = (1f - scale.value) * -40f
        },
    )
}

@Composable
private fun Figure(value: String, label: String) {
    Column(
        Modifier.width(84.dp).semantics(mergeDescendants = true) { },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = MaterialTheme.typography.titleMedium)
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = LocalPerdeColors.current.textMuted,
            textAlign = TextAlign.Center,
        )
    }
}
