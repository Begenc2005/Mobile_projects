package tm.yakyn.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.launch
import tm.yakyn.LocalGraph
import tm.yakyn.R
import tm.yakyn.core.ProfileCard
import tm.yakyn.service.NearService
import tm.yakyn.ui.parts.Avatar
import tm.yakyn.ui.parts.Field
import tm.yakyn.ui.parts.Glyph
import tm.yakyn.ui.parts.LightButton
import tm.yakyn.ui.parts.Line
import tm.yakyn.ui.parts.Panel
import tm.yakyn.ui.parts.PlainButton
import tm.yakyn.ui.parts.SectionTitle
import tm.yakyn.ui.parts.backdrop
import tm.yakyn.ui.parts.pictureGlass
import tm.yakyn.ui.people.LightPicker
import tm.yakyn.ui.people.rememberAvatarPicker
import tm.yakyn.ui.theme.Light
import tm.yakyn.ui.theme.Motion
import tm.yakyn.ui.theme.Shapes
import tm.yakyn.ui.theme.Type
import tm.yakyn.ui.theme.Yakyn
import tm.yakyn.yakyn

/** Hello, who are you, and what may the app do. */
@Composable
fun Onboarding() {
    val graph = LocalGraph.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf("") }
    var title by rememberSaveable { mutableStateOf("") }
    var avatar by rememberSaveable { mutableStateOf<String?>(null) }
    // A light of one's own from the start, so that not everybody glows the same.
    var accent by rememberSaveable { mutableIntStateOf(Light.all.indices.random()) }
    val light = Light.of(accent)
    BackHandler(step > 0) { step-- }
    Box(Modifier.fillMaxSize().backdrop(step + 1, light, 0.4f + step * 0.3f)) {
        AnimatedContent(
            step, Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding(),
            transitionSpec = {
                val direction = if (targetState > initialState) 1 else -1
                (slideInHorizontally(Motion.settle()) { it / 3 * direction } + fadeIn(tween(260, 60))) togetherWith
                    (slideOutHorizontally(Motion.settle()) { -it / 3 * direction } + fadeOut(tween(160)))
            },
            label = "step",
        ) { shown ->
            Column(Modifier.fillMaxSize().padding(horizontal = 26.dp, vertical = 20.dp)) {
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                    when (shown) {
                        0 -> Hello()
                        1 -> WhoAreYou(name, title, avatar, accent, { name = it }, { title = it }, { avatar = it }, { accent = it })
                        else -> Permissions()
                    }
                }
                LightButton(
                    stringResource(listOf(R.string.begin, R.string.next, R.string.start)[shown]), Modifier.fillMaxWidth().padding(top = 14.dp),
                    enabled = shown != 1 || name.isNotBlank(), light = light,
                ) {
                    if (shown < 2) {
                        step++
                    } else {
                        scope.launch {
                            graph.messenger.setProfile(ProfileCard(name.trim(), title.trim(), avatar = avatar, accent = accent))
                            context.yakyn.connect()
                            NearService.refresh(context)
                        }
                    }
                }
            }
        }
    }
}

/** The logo comes to life: two people drift towards each other, and where they meet there is light. */
@Composable
private fun Hello() {
    val near = remember { Animatable(0f) }
    LaunchedEffect(Unit) { near.animateTo(1f, tween(1_700, 250, Motion.arrive)) }
    val breath = rememberInfiniteTransition(label = "breath").animateFloat(0f, 1f, infiniteRepeatable(tween(5_200, easing = LinearEasing)), label = "breath")
    val lamp = Light.of(0)
    val dark = Yakyn.palette.dark
    Box(
        Modifier.fillMaxWidth().height(330.dp).drawBehind {
            val side = size.minDimension * 0.52f
            val shape = Shapes.octagon(Size(side, side))
            val sway = sin(breath.value * 2 * PI.toFloat())
            val gap = side * (0.98f - 0.50f * near.value + 0.035f * sway * near.value)
            val y = center.y - side / 2
            val left = center.x - gap / 2 - side / 2
            val right = center.x + gap / 2 - side / 2
            val lit = near.value * (0.85f + 0.15f * sway)
            drawCircle(Brush.radialGradient(listOf(lamp.deep.copy(alpha = 0.5f * lit), Color.Transparent), center, side), side, center)
            translate(left, y) { drawPath(shape, Brush.linearGradient(listOf(Color(0xFF8FD0F5), Color(0xFF3E84B8)), Offset.Zero, Offset(side, side))) }
            translate(right, y) { drawPath(shape, Brush.linearGradient(if (dark) listOf(Color(0xFFD9EEFB), Color(0xFF7DB9E2)) else listOf(Color(0xFFBFE2F8), Color(0xFF6BAEDD)), Offset.Zero, Offset(side, side)), alpha = 0.94f) }
            val lens = androidx.compose.ui.graphics.Path().apply { addPath(shape, Offset(left, y)) }
            clipPath(lens) {
                translate(right, y) { drawPath(shape, Brush.linearGradient(listOf(Color(0xFFFFDE97), Color(0xFFFF9438)), Offset.Zero, Offset(side * 0.4f, side)), alpha = near.value.coerceIn(0f, 1f), blendMode = BlendMode.SrcOver) }
            }
        },
    )
    Text(stringResource(R.string.hello_title), style = Type.hero, textAlign = TextAlign.Center)
    Text(stringResource(R.string.hello_text), Modifier.padding(top = 14.dp), style = Type.body, color = Yakyn.palette.soft, textAlign = TextAlign.Center)
}

@Composable
private fun WhoAreYou(
    name: String, title: String, avatar: String?, accent: Int,
    onName: (String) -> Unit, onTitle: (String) -> Unit, onAvatar: (String) -> Unit, onAccent: (Int) -> Unit,
) {
    val pick = rememberAvatarPicker(onAvatar)
    Text(stringResource(R.string.who_are_you), Modifier.fillMaxWidth().padding(top = 18.dp), style = Type.hero)
    Text(stringResource(R.string.who_are_you_text), Modifier.fillMaxWidth().padding(top = 8.dp), style = Type.body, color = Yakyn.palette.soft)
    Box(Modifier.padding(vertical = 26.dp).clickable(null, null, onClick = pick)) {
        Avatar(name, avatar, accent, 138.dp, lit = true)
        Box(Modifier.align(Alignment.BottomEnd).size(42.dp).background(pictureGlass, Shapes.person), contentAlignment = Alignment.Center) {
            Glyph(R.drawable.ph_camera_fill, Color.White, size = 21.dp, description = stringResource(R.string.choose_photo))
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Field(name, onName, stringResource(R.string.name), icon = R.drawable.ph_user, limit = 60, keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
        Field(title, onTitle, stringResource(R.string.job_title), icon = R.drawable.ph_briefcase, limit = 80, keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        SectionTitle(stringResource(R.string.your_light))
        LightPicker(accent, onAccent)
    }
}

@Composable
private fun Permissions() {
    val context = LocalContext.current
    var checked by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        checked++
        onPauseOrDispose {}
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { checked++ }
    fun has(vararg permissions: String) = permissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    Text(stringResource(R.string.permissions_title), Modifier.fillMaxWidth().padding(top = 18.dp), style = Type.hero)
    Text(stringResource(R.string.permissions_text), Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 22.dp), style = Type.body, color = Yakyn.palette.soft)
    Panel {
        @Composable
        fun Wish(icon: Int, title: Int, text: Int, granted: Boolean, onAsk: () -> Unit) = Line(
            stringResource(title), icon = icon, text = stringResource(text), iconTint = Yakyn.light.text(),
            end = {
                if (granted) Glyph(R.drawable.ph_check_circle_fill, Yakyn.palette.leaf, size = 28.dp) else PlainButton(stringResource(R.string.allow), onClick = onAsk)
            },
        )
        // Reading the counter makes this look again whenever something may have changed.
        checked.let {
            if (Build.VERSION.SDK_INT >= 33) {
                Wish(R.drawable.ph_bell, R.string.permission_notifications, R.string.permission_notifications_text, has(Manifest.permission.POST_NOTIFICATIONS)) {
                    ask.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                }
            }
            Wish(R.drawable.ph_microphone, R.string.permission_media, R.string.permission_media_text, has(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)) {
                ask.launch(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA))
            }
            Wish(R.drawable.ph_battery_charging, R.string.permission_battery, R.string.permission_battery_text, context.mayStayAwake()) { context.askToStayAwake() }
        }
    }
    Row(Modifier.padding(top = 18.dp, start = 6.dp, end = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Glyph(R.drawable.ph_shield_check, Yakyn.palette.leaf)
        Text(stringResource(R.string.nothing_leaves), style = Type.small, color = Yakyn.palette.soft)
    }
}
