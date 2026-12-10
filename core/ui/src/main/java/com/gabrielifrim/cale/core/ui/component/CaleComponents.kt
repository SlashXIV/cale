package com.gabrielifrim.cale.core.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gabrielifrim.cale.core.ui.motion.CaleMotion
import com.gabrielifrim.cale.core.ui.motion.MotionLevel
import com.gabrielifrim.cale.core.ui.theme.CaleTheme

object CaleRadius {
    val Outer = RoundedCornerShape(12.dp)
    val Inner = RoundedCornerShape(8.dp)
    val Control = RoundedCornerShape(6.dp)
    val Gauge = RoundedCornerShape(4.dp)
}

@Composable
fun CaleIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = CaleTheme.colors.ink,
    size: Dp = 20.dp,
) {
    Image(
        imageVector = imageVector,
        contentDescription = contentDescription,
        colorFilter = ColorFilter.tint(tint),
        modifier = modifier.size(size),
    )
}

@Composable
fun CaleCard(
    modifier: Modifier = Modifier,
    borderColor: Color = CaleTheme.colors.edgeSubtle,
    backgroundColor: Color = CaleTheme.colors.surface,
    contentPadding: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .clip(CaleRadius.Outer)
            .background(backgroundColor)
            .border(1.dp, borderColor, CaleRadius.Outer)
            .padding(contentPadding),
        content = content,
    )
}

@Composable
fun CaleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = CaleTheme.colors.ink,
    active: Boolean = false,
) {
    val colors = CaleTheme.colors
    val haptics = CaleTheme.haptics
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(48.dp)
            .clip(CaleRadius.Inner)
            .background(if (active) colors.accentTint else colors.surface)
            .border(1.dp, if (active) colors.accent else colors.edgeSubtle, CaleRadius.Inner)
            .semantics {
                this.contentDescription = contentDescription
                this.role = Role.Button
            }
            .clickable {
                haptics.tick()
                onClick()
            },
    ) {
        CaleIcon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) colors.accent else tint,
            size = 20.dp,
        )
    }
}

@Composable
fun CaleButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
) {
    val colors = CaleTheme.colors
    val haptics = CaleTheme.haptics
    val bg = when {
        !enabled -> colors.recess
        primary -> colors.accent
        else -> colors.surface2
    }
    val fg = when {
        !enabled -> colors.dim
        primary -> colors.onAccent
        else -> colors.ink
    }
    val border = when {
        !enabled -> colors.edgeSubtle
        primary -> colors.accent
        else -> colors.edge
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(CaleRadius.Inner)
            .background(bg)
            .border(1.dp, border, CaleRadius.Inner)
            .semantics { role = Role.Button }
            .clickable(enabled = enabled) {
                haptics.tick()
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        BasicText(
            text = text,
            style = CaleTheme.typography.action.copy(color = fg),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun CaleChoiceChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CaleTheme.colors
    val haptics = CaleTheme.haptics
    val bg = if (selected) colors.accent else colors.surface
    val fg = if (selected) colors.onAccent else colors.ink
    val border = if (selected) colors.accent else colors.edgeSubtle

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .clip(CaleRadius.Inner)
            .background(bg)
            .border(1.dp, border, CaleRadius.Inner)
            .semantics {
                this.role = Role.Tab
                this.selected = selected
            }
            .clickable {
                haptics.tick()
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        BasicText(
            text = text,
            style = CaleTheme.typography.action.copy(color = fg),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun CaleTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    leadingIcon: ImageVector,
    clearContentDescription: String,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    focusRequester: FocusRequester? = null,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(CaleRadius.Inner)
            .background(colors.recess)
            .border(1.dp, colors.edge, CaleRadius.Inner)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        CaleIcon(imageVector = leadingIcon, contentDescription = null, tint = colors.dim, size = 18.dp)
        Spacer(modifier = Modifier.width(10.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                BasicText(
                    text = placeholder,
                    style = typography.body.copy(color = colors.dim),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val fieldModifier = Modifier
                .fillMaxWidth()
                .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
                .semantics { contentDescription = placeholder }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                textStyle = typography.body.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.accent),
                modifier = fieldModifier,
            )
        }
        if (value.isNotEmpty()) {
            Spacer(modifier = Modifier.width(4.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CaleRadius.Control)
                    .semantics {
                        this.contentDescription = clearContentDescription
                        this.role = Role.Button
                    }
                    .clickable { onValueChange("") },
            ) {
                CaleIcon(
                    imageVector = com.gabrielifrim.cale.core.ui.icon.CaleIcons.Close,
                    contentDescription = null,
                    tint = colors.ink2,
                    size = 16.dp,
                )
            }
        }
    }
}

@Composable
fun CaleSectionHeading(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = CaleTheme.typography.section,
) {
    BasicText(
        text = text,
        style = style.copy(color = CaleTheme.colors.ink),
        modifier = modifier.semantics { heading() },
    )
}

/**
 * Barre segmentée de stockage (moment « Pesée de cale » : animée une seule fois
 * via scaleX en mode FULL, statique en REDUCED / NONE).
 */
@Composable
fun StorageGaugeBar(
    segments: List<Pair<Float, Color>>,
    modifier: Modifier = Modifier,
) {
    val colors = CaleTheme.colors
    val motion = CaleTheme.motion
    val progress = remember { Animatable(if (motion == MotionLevel.FULL) 0f else 1f) }

    LaunchedEffect(motion) {
        if (motion == MotionLevel.FULL) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = CaleMotion.DURATION_ENTER_MS, easing = CaleMotion.Enter),
            )
        } else {
            progress.snapTo(1f)
        }
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(12.dp)
            .clip(CaleRadius.Gauge)
            .background(colors.recess)
            .padding(2.dp),
    ) {
        val visibleSegments = segments.filter { it.first > 0.005f }
        val usedFraction = visibleSegments.sumOf { it.first.toDouble() }.toFloat().coerceIn(0f, 1f)
        visibleSegments.forEach { (fraction, color) ->
            Box(
                modifier = Modifier
                    .weight(fraction)
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = progress.value
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                    }
                    .clip(RoundedCornerShape(2.dp))
                    .background(color),
            )
        }
        val freeWeight = (1f - usedFraction).coerceAtLeast(0f)
        if (freeWeight > 0.005f) {
            Spacer(modifier = Modifier.weight(freeWeight))
        }
    }
}

@Composable
fun CaleSheetOverlay(
    dismissContentDescription: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = CaleTheme.colors
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .semantics { contentDescription = dismissContentDescription }
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(colors.surface2)
                .border(1.dp, colors.edge, RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                // Consomme les appuis sur la feuille : sans cela, ils remontent au voile et la ferment.
                .pointerInput(Unit) { detectTapGestures { } }
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            content = content,
        )
    }
}
