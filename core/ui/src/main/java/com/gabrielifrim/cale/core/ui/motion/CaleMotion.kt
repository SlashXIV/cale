package com.gabrielifrim.cale.core.ui.motion

import android.content.Context
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.Immutable
import com.gabrielifrim.cale.core.domain.model.MotionPreference

enum class MotionLevel {
    FULL,
    REDUCED,
    NONE,
}

/**
 * Courbes et durées communes à toute la famille d'apps (atelier/DESIGN.md § 5).
 */
object CaleMotion {
    val Enter = CubicBezierEasing(0.2f, 0.7f, 0.2f, 1.0f)
    val Transition = CubicBezierEasing(0.65f, 0.0f, 0.35f, 1.0f)
    val Release = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1.2f)

    const val DURATION_ENTER_MS = 500
    const val DURATION_TRANSITION_MS = 640
    const val DURATION_CALM_MS = 180

    /**
     * Le réglage Android « Supprimer les animations » (scale == 0) gagne toujours.
     */
    fun resolveLevel(preference: MotionPreference, animatorDurationScale: Float): MotionLevel {
        if (animatorDurationScale <= 0f) return MotionLevel.NONE
        return when (preference) {
            MotionPreference.EXPRESSIVE -> MotionLevel.FULL
            MotionPreference.SOBRE -> MotionLevel.REDUCED
        }
    }

    fun readSystemAnimatorScale(context: Context): Float =
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
}

@Immutable
class CaleHaptics(
    private val view: View?,
    private val enabled: Boolean,
) {
    fun tick() {
        if (!enabled || view == null) return
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    fun confirm() {
        if (!enabled || view == null) return
        val code = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        view.performHapticFeedback(code)
    }
}
