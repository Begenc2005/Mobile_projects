package tm.perde

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import tm.perde.feature.piano.PlayRoute
import tm.perde.feature.piano.PlayScreen
import tm.perde.feature.settings.SettingsRoute
import tm.perde.feature.settings.SettingsScreen

@Composable
fun PerdeNavigation() {
    val navigation = rememberNavController()
    NavHost(
        navController = navigation,
        startDestination = PlayRoute,
        enterTransition = { fadeIn() },
        exitTransition = { fadeOut() },
    ) {
        composable<PlayRoute> {
            FullScreen()
            PlayScreen(
                onOpenSettings = {
                    navigation.navigate(SettingsRoute) { launchSingleTop = true }
                },
            )
        }
        composable<SettingsRoute> {
            SettingsScreen(onBack = { navigation.popBackStack(PlayRoute, inclusive = false) })
        }
    }
}

/**
 * Hides the system bars while playing. Besides the extra room, this keeps the Home gesture from
 * stealing touches at the front edge of the keys; a swipe still brings the bars back.
 */
@Composable
private fun FullScreen() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { controller.show(WindowInsetsCompat.Type.systemBars()) }
    }
}
