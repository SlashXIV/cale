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
import com.gabrielifrim.cale.core.ui.motion.CaleMotion
import com.gabrielifrim.cale.core.ui.motion.MotionLevel
import com.gabrielifrim.cale.core.ui.theme.CaleTheme
import com.gabrielifrim.cale.feature.browser.BrowserScreen
import com.gabrielifrim.cale.feature.browser.DualPaneScreen
import com.gabrielifrim.cale.feature.browser.DuplicatesScreen
import com.gabrielifrim.cale.feature.browser.StorageAnalyzerScreen
import com.gabrielifrim.cale.feature.browser.TextViewerScreen
import com.gabrielifrim.cale.feature.browser.TrashScreen
import com.gabrielifrim.cale.feature.home.HomeScreen
import com.gabrielifrim.cale.feature.settings.SettingsScreen
import kotlinx.serialization.Serializable

@Serializable
private data object HomeRoute

@Serializable
private data class BrowserRoute(val path: String)

@Serializable
private data object SettingsRoute

@Serializable
private data object TrashRoute

@Serializable
private data class TextViewerRoute(val path: String)

@Serializable
private data class AnalyzerRoute(val path: String)

@Serializable
private data object DualPaneRoute

@Serializable
private data class DuplicatesRoute(val path: String)

@Composable
fun CaleNavHost(
    versionName: String,
    onRequestBiometricAuth: (title: String, subtitle: String, onSuccess: () -> Unit, onUnavailable: () -> Unit) -> Unit,
) {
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
                onOpenAnalyzer = { path -> navController.navigate(AnalyzerRoute(path.raw)) },
                onOpenDualPane = { navController.navigate(DualPaneRoute) },
                onOpenDuplicates = { path -> navController.navigate(DuplicatesRoute(path.raw)) },
                onOpenTrash = { navController.navigate(TrashRoute) },
                onOpenSettings = { navController.navigate(SettingsRoute) },
            )
        }
        // BrowserViewModel lit l'argument « path » dans son SavedStateHandle.
        composable<BrowserRoute> {
            BrowserScreen(
                onBackToHome = { navController.popBackStack() },
                onOpenTextViewer = { path -> navController.navigate(TextViewerRoute(path.raw)) },
                onOpenAnalyzer = { path -> navController.navigate(AnalyzerRoute(path.raw)) },
            )
        }
        composable<SettingsRoute> {
            SettingsScreen(
                versionName = versionName,
                onBack = { navController.popBackStack() },
                onRequestBiometricAuth = onRequestBiometricAuth,
            )
        }
        composable<TrashRoute> {
            TrashScreen(
                onBack = { navController.popBackStack() },
            )
        }
        composable<TextViewerRoute> {
            TextViewerScreen(
                onBack = { navController.popBackStack() },
            )
        }
        composable<AnalyzerRoute> {
            StorageAnalyzerScreen(
                onBack = { navController.popBackStack() },
                onOpenInBrowser = { path -> navController.navigate(BrowserRoute(path.raw)) },
            )
        }
        composable<DualPaneRoute> {
            DualPaneScreen(
                onBack = { navController.popBackStack() },
            )
        }
        composable<DuplicatesRoute> {
            DuplicatesScreen(
                onBack = { navController.popBackStack() },
            )
        }
    }
}
