package com.gabrielifrim.cale

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.ui.motion.CaleMotion
import com.gabrielifrim.cale.core.ui.motion.MotionLevel
import com.gabrielifrim.cale.core.ui.theme.CaleTheme
import com.gabrielifrim.cale.feature.browser.BrowserScreen
import com.gabrielifrim.cale.feature.home.HomeScreen
import com.gabrielifrim.cale.feature.settings.SettingsScreen
import kotlinx.serialization.Serializable

@Serializable
private data object HomeRoute

@Serializable
private data class BrowserRoute(val path: String)

@Serializable
private data object SettingsRoute

@Composable
fun CaleNavHost(versionName: String) {
    val navController = rememberNavController()
    val motion = CaleTheme.motion

    val enterTransition = when (motion) {
        MotionLevel.NONE -> EnterTransition.None
        MotionLevel.REDUCED -> fadeIn(tween(CaleMotion.DURATION_CALM_MS))
        MotionLevel.FULL -> fadeIn(tween(CaleMotion.DURATION_CALM_MS, easing = CaleMotion.Enter))
    }
    val exitTransition = when (motion) {
        MotionLevel.NONE -> ExitTransition.None
        MotionLevel.REDUCED -> fadeOut(tween(CaleMotion.DURATION_CALM_MS))
        MotionLevel.FULL -> fadeOut(tween(CaleMotion.DURATION_CALM_MS, easing = CaleMotion.Enter))
    }

    NavHost(
        navController = navController,
        startDestination = HomeRoute,
        enterTransition = { enterTransition },
        exitTransition = { exitTransition },
        popEnterTransition = { enterTransition },
        popExitTransition = { exitTransition },
    ) {
        composable<HomeRoute> {
            HomeScreen(
                onOpenPath = { path -> navController.navigate(BrowserRoute(path.raw)) },
                onOpenSettings = { navController.navigate(SettingsRoute) },
            )
        }
        composable<BrowserRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<BrowserRoute>()
            BrowserScreen(
                initialPath = FsPath(route.path),
                onBackToHome = { navController.popBackStack() },
            )
        }
        composable<SettingsRoute> {
            SettingsScreen(
                versionName = versionName,
                onBack = { navController.popBackStack() },
            )
        }
    }
}
