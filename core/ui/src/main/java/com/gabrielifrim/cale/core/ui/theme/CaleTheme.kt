package com.gabrielifrim.cale.core.ui.theme

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.LocalView
import com.gabrielifrim.cale.core.ui.motion.CaleHaptics
import com.gabrielifrim.cale.core.ui.motion.MotionLevel
import kotlinx.coroutines.launch

val LocalCaleColors = staticCompositionLocalOf { CalePalettes.CaleNuit }
val LocalCaleTypography = staticCompositionLocalOf { CaleTypography() }
val LocalCaleMotion = staticCompositionLocalOf { MotionLevel.FULL }
val LocalCaleHaptics = staticCompositionLocalOf { CaleHaptics(view = null, enabled = false) }

object CaleTheme {
    val colors: CalePalette @Composable get() = LocalCaleColors.current
    val typography: CaleTypography @Composable get() = LocalCaleTypography.current
    val motion: MotionLevel @Composable get() = LocalCaleMotion.current
    val haptics: CaleHaptics @Composable get() = LocalCaleHaptics.current
}

/**
 * Indication de pression maison sur compose.foundation (sans ripple Material).
 */
private data class CalePressIndication(val color: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        PressOverlayNode(interactionSource, color)

    private class PressOverlayNode(
        private val interactionSource: InteractionSource,
        private val overlayColor: Color,
    ) : Modifier.Node(), DrawModifierNode {
        private var pressed = false

        override fun onAttach() {
            coroutineScope.launch {
                interactionSource.interactions.collect { interaction ->
                    val next = when (interaction) {
                        is PressInteraction.Press -> true
                        is PressInteraction.Release, is PressInteraction.Cancel -> false
                        else -> pressed
                    }
                    if (next != pressed) {
                        pressed = next
                        invalidateDraw()
                    }
                }
            }
        }

        override fun ContentDrawScope.draw() {
            drawContent()
            if (pressed) {
                drawRect(color = overlayColor)
            }
        }
    }
}

@Composable
fun CaleTheme(
    darkTheme: Boolean = true,
    motionLevel: MotionLevel = MotionLevel.FULL,
    hapticsEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) CalePalettes.CaleNuit else CalePalettes.PierreDeQuai
    val typography = CaleTypography()
    val view = LocalView.current
    val haptics = CaleHaptics(view = view, enabled = hapticsEnabled)
    val indication = CalePressIndication(colors.ink.copy(alpha = 0.08f))

    CompositionLocalProvider(
        LocalCaleColors provides colors,
        LocalCaleTypography provides typography,
        LocalCaleMotion provides motionLevel,
        LocalCaleHaptics provides haptics,
        LocalIndication provides indication,
        content = content,
    )
}
