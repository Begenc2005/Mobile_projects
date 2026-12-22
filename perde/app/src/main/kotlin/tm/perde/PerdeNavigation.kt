package tm.perde

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import tm.perde.core.midi.library.ItemKind
import tm.perde.core.midi.library.MusicLibrary
import tm.perde.feature.learn.SongsRoute
import tm.perde.feature.learn.SongsScreen
import tm.perde.feature.learn.game.GameRoute
import tm.perde.feature.learn.game.GameScreen
import tm.perde.feature.piano.PlayRoute
import tm.perde.feature.piano.PlayScreen
import tm.perde.feature.settings.SettingsRoute
import tm.perde.feature.settings.SettingsScreen
import tm.perde.feature.studio.LibraryRoute
import tm.perde.feature.studio.LibraryScreen

@Composable
fun PerdeNavigation() {
    val navigation = rememberNavController()
    // A second quick tap on Back must not pop the piano itself.
    fun back() {
        if (navigation.previousBackStackEntry != null) navigation.popBackStack()
    }
    NavHost(
        navController = navigation,
        startDestination = PlayRoute,
        enterTransition = { fadeIn() },
        exitTransition = { fadeOut() },
    ) {
        fun open(route: Any) = navigation.navigate(route) { launchSingleTop = true }
        composable<PlayRoute> {
            FullScreen()
            PlayScreen(
                onOpenSongs = { open(SongsRoute) },
                onOpenLibrary = { open(LibraryRoute) },
                onOpenSettings = { open(SettingsRoute) },
            )
        }
        composable<SongsRoute> {
            SongsScreen(
                onBack = ::back,
                onOpen = { open(GameRoute(it)) },
                onOpenLibrary = { open(LibraryRoute) },
            )
        }
        composable<LibraryRoute> {
            LibraryScreen(
                onBack = ::back,
                onOpen = { open(GameRoute(MusicLibrary.songId(it), watch = it.kind == ItemKind.Recording)) },
            )
        }
        composable<GameRoute> {
            FullScreen()
            GameScreen(onLeave = ::back)
        }
        composable<SettingsRoute> { SettingsScreen(onBack = ::back) }
    }
}

/**
 * Hides the system bars while playing. Besides the extra room, this keeps the Home gesture from
 * stealing touches at the front edge of the keys; a swipe still brings the bars back.
 */
@Composable
private fun FullScreen() {
    val window = LocalActivity.current?.window ?: return
    val controller = remember(window) { WindowCompat.getInsetsController(window, window.decorView) }
    // Older versions drop the request while the window has no focus yet, and any version may bring
    // the bars back after a dialog, so ask again each time focus arrives.
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(controller, focused) {
        if (focused) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }
    DisposableEffect(controller) {
        onDispose { controller.show(WindowInsetsCompat.Type.systemBars()) }
    }
}
