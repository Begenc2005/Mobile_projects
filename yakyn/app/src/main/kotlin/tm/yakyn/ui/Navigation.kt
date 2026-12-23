package tm.yakyn.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import tm.yakyn.LocalGraph
import tm.yakyn.R
import tm.yakyn.call.CallActivity
import tm.yakyn.call.Phase
import tm.yakyn.ui.chat.ChatScreen
import tm.yakyn.ui.home.HomeScreen
import tm.yakyn.ui.parts.Glyph
import tm.yakyn.ui.parts.LocalOverlays
import tm.yakyn.ui.people.ChatPicker
import tm.yakyn.ui.people.EditProfileScreen
import tm.yakyn.ui.people.GroupScreen
import tm.yakyn.ui.people.NewChatScreen
import tm.yakyn.ui.people.NewGroupScreen
import tm.yakyn.ui.people.PersonScreen
import tm.yakyn.ui.theme.Motion
import tm.yakyn.ui.theme.Shapes
import tm.yakyn.ui.theme.Type
import tm.yakyn.ui.theme.lifted

@Serializable object HomeRoute
@Serializable data class ChatRoute(val id: String)
@Serializable data class PersonRoute(val id: String)
@Serializable data class GroupRoute(val id: String)
@Serializable object NewChatRoute
@Serializable object NewGroupRoute
@Serializable object EditProfileRoute
@Serializable data class SettingsRoute(val section: String)
@Serializable data class GalleryRoute(val chat: String, val message: String)

@OptIn(ExperimentalSharedTransitionApi::class)
private val LocalShared = compositionLocalOf<SharedTransitionScope?> { null }
private val LocalPageScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** Lets the picture of a person or group fly from one screen to the next. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedAvatar(id: String): Modifier {
    val shared = LocalShared.current ?: return this
    val page = LocalPageScope.current ?: return this
    return with(shared) {
        this@sharedAvatar.sharedElement(rememberSharedContentState("avatar $id"), page, boundsTransform = { _, _ -> Motion.settle() })
    }
}

/** What another part of the system asks the app to do. */
sealed interface Wish {
    data class OpenChat(val id: String) : Wish

    data class SendFiles(val files: List<Uri>, val text: String) : Wish
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Navigation(wish: Wish?, onGranted: () -> Unit) {
    val navigation = rememberNavController()
    val graph = LocalGraph.current
    val overlays = LocalOverlays.current
    val go = rememberGo(navigation)
    LaunchedEffect(wish) {
        if (wish is Wish.OpenChat) {
            navigation.navigate(ChatRoute(wish.id)) { popUpTo(HomeRoute) }
            onGranted()
        }
    }
    val cannotRead = stringResource(R.string.cannot_read_file)
    ChatPicker(wish is Wish.SendFiles, stringResource(R.string.send_to), onGranted) { chats ->
        val sending = wish as? Wish.SendFiles ?: return@ChatPicker
        chats.singleOrNull()?.let(go::chat)
        graph.scope.launch {
            if (sending.files.isEmpty()) chats.forEach { graph.messenger.send(it, sending.text) }
            for (uri in sending.files) runCatching { graph.importer.prepare(uri) }
                .onSuccess { ready -> chats.forEach { graph.messenger.send(it, "", ready.kind, ready.file) } }
                .onFailure { overlays.tell(cannotRead, R.drawable.ph_warning_circle) }
        }
    }
    Box(Modifier.fillMaxSize()) {
        SharedTransitionLayout {
            CompositionLocalProvider(LocalShared provides this) {
                NavHost(
                    navigation, HomeRoute, Modifier.fillMaxSize(),
                    enterTransition = { slideInHorizontally(Motion.settle()) { it } + fadeIn(tween(120)) },
                    exitTransition = { slideOutHorizontally(Motion.settle()) { -it / 4 } + fadeOut(tween(260), 0.35f) },
                    popEnterTransition = { slideInHorizontally(Motion.settle()) { -it / 4 } + fadeIn(tween(220), 0.35f) },
                    popExitTransition = { slideOutHorizontally(Motion.settle()) { it } + scaleOut(Motion.settle(), 0.92f) },
                ) {
                    page<HomeRoute> { HomeScreen(go) }
                    page<ChatRoute> { ChatScreen(it.toRoute<ChatRoute>().id, go) }
                    page<PersonRoute> { PersonScreen(it.toRoute<PersonRoute>().id, go) }
                    page<GroupRoute> { GroupScreen(it.toRoute<GroupRoute>().id, go) }
                    page<NewChatRoute> { NewChatScreen(go) }
                    page<NewGroupRoute> { NewGroupScreen(go) { id -> navigation.navigate(ChatRoute(id)) { popUpTo(HomeRoute) } } }
                    page<EditProfileRoute> { EditProfileScreen(go) }
                    page<SettingsRoute> { SettingsScreen(Section.valueOf(it.toRoute<SettingsRoute>().section), go) }
                    composable<GalleryRoute>(
                        enterTransition = { fadeIn(tween(200)) + scaleIn(Motion.settle(), 0.9f) },
                        popExitTransition = { fadeOut(tween(180)) + slideOutVertically(tween(220)) { it / 6 } },
                    ) { GalleryScreen(it.toRoute<GalleryRoute>().chat, it.toRoute<GalleryRoute>().message, go) }
                }
            }
        }
        OngoingCall(Modifier.align(Alignment.TopCenter))
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
private inline fun <reified T : Any> androidx.navigation.NavGraphBuilder.page(crossinline content: @Composable (NavBackStackEntry) -> Unit) =
    composable<T> { entry -> CompositionLocalProvider(LocalPageScope provides this) { content(entry) } }

@Composable
private fun rememberGo(navigation: NavHostController): Go {
    val graph = LocalGraph.current
    val context = LocalContext.current
    val overlays = LocalOverlays.current
    val scope = rememberCoroutineScope()
    val nobody = stringResource(R.string.nobody_to_call)
    var pending by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    fun ring(chat: String, video: Boolean) {
        scope.launch {
            if (graph.calls.state.value != null || graph.calls.call(chat, video)) {
                context.startActivity(CallActivity.intent(context))
            } else {
                overlays.tell(nobody, R.drawable.ph_phone_x)
            }
        }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        val wanted = pending ?: return@rememberLauncherForActivityResult
        pending = null
        // Without a camera one can still talk, without a microphone there is no call.
        if (granted[Manifest.permission.RECORD_AUDIO] != false) ring(wanted.first, wanted.second)
    }
    return remember(navigation) {
        object : Go {
            override fun back() { navigation.popBackStack() }
            override fun chat(id: String) = navigation.navigate(ChatRoute(id)) { popUpTo(HomeRoute) }
            override fun person(id: String) = navigation.navigate(PersonRoute(id)) { launchSingleTop = true }
            override fun group(id: String) = navigation.navigate(GroupRoute(id)) { launchSingleTop = true }
            override fun newChat() = navigation.navigate(NewChatRoute) { launchSingleTop = true }
            override fun newGroup() = navigation.navigate(NewGroupRoute) { launchSingleTop = true }
            override fun editProfile() = navigation.navigate(EditProfileRoute) { launchSingleTop = true }
            override fun settings(section: Section) = navigation.navigate(SettingsRoute(section.name)) { launchSingleTop = true }
            override fun gallery(chat: String, message: String) = navigation.navigate(GalleryRoute(chat, message)) { launchSingleTop = true }
            override fun call(chat: String, video: Boolean) {
                val needed = listOfNotNull(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA.takeIf { video })
                    .filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
                if (needed.isEmpty()) {
                    ring(chat, video)
                } else {
                    pending = chat to video
                    ask.launch(needed.toTypedArray())
                }
            }
        }
    }
}

/** The way back into a call that goes on while one does something else. */
@Composable
private fun OngoingCall(modifier: Modifier) {
    val graph = LocalGraph.current
    val context = LocalContext.current
    val call by graph.calls.state.collectAsState()
    var now by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    val visible = call != null && call?.phase != Phase.Ended && call?.phase != Phase.Ringing
    LaunchedEffect(visible) {
        while (visible) {
            now = android.os.SystemClock.elapsedRealtime()
            delay(500)
        }
    }
    AnimatedVisibility(visible, modifier.statusBarsPadding(), enter = slideInVertically(Motion.settle()) { -it } + fadeIn(), exit = slideOutVertically(Motion.settle()) { -it } + fadeOut()) {
        Row(
            Modifier.padding(4.dp).lifted(Shapes.capsule, 8.dp).clip(Shapes.capsule).background(Color(0xFF178F62))
                .clickable { context.startActivity(CallActivity.intent(context)) }.padding(horizontal = 16.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            val white = Color.White
            Glyph(if (call?.video == true) R.drawable.ph_video_camera_fill else R.drawable.ph_phone_fill, white, size = 17.dp)
            val since = call?.connectedAt ?: 0
            Text(stringResource(R.string.back_to_call), style = Type.label, color = white)
            if (since > 0) Text(duration(now - since), style = Type.label, color = white)
        }
    }
}
