package com.petalquest.core.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

object PetalMotion {
    const val Press = 80
    const val Release = 155
    const val Selection = 180
    const val Status = 210
    const val Expand = 240
    const val Arrival = 280
    const val Lens = 380
    const val Progress = 460
    const val Level = 1200
    const val CompanionFrame = 125L
    const val Evolution = 680
    const val BrandHold = 2000L
    const val TravelDp = 8
    const val PressedScale = .975f
    const val SelectedScale = 1.11f

    fun scale(pressed: Boolean, enabled: Boolean) = if (pressed && enabled) PressedScale else 1f
    fun settle() = spring<Float>(dampingRatio = 1f, stiffness = 900f)
}

@Composable
fun Modifier.petalPress(source: MutableInteractionSource, enabled: Boolean = true): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(PetalMotion.scale(pressed, enabled),
        tween(if (pressed) PetalMotion.Press else PetalMotion.Release), label = "Press")
    return graphicsLayer { scaleX = scale; scaleY = scale }
}

@Composable
fun petalSelectionFeedback(): () -> Unit {
    val view = LocalView.current
    return remember(view) { { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); Unit } }
}

@Composable
fun petalProgress(value: Float): State<Float> =
    animateFloatAsState(value.coerceIn(0f, 1f), tween(PetalMotion.Progress, easing = FastOutSlowInEasing), label = "Progress")

@Composable
fun rememberPetalScrolls(vararg owner: Any?): (String) -> androidx.compose.foundation.ScrollState {
    val positions = remember(*owner) { mutableMapOf<String, androidx.compose.foundation.ScrollState>() }
    return { route -> positions.getOrPut(route) { androidx.compose.foundation.ScrollState(0) } }
}

@Composable
fun PetalTrack(confirmed: Int, pending: Int = 0) {
    val solid = confirmed.coerceIn(0, 100)
    val total = (solid + pending.coerceIn(0,100)).coerceAtMost(100)
    val primary = androidx.compose.material3.MaterialTheme.colorScheme.primary
    val secondary = androidx.compose.material3.MaterialTheme.colorScheme.secondary
    val background = androidx.compose.material3.MaterialTheme.colorScheme.background
    val earned by petalProgress(solid / 100f)
    val projected by petalProgress(total / 100f)
    Canvas(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(4.dp)).semantics {
        progressBarRangeInfo = ProgressBarRangeInfo(solid.toFloat(), 0f..100f)
        stateDescription = if (total > solid) "$solid confirmed, ${total-solid} awaiting review" else "$solid of 100"
    }) {
        drawRect(background)
        fun segment(fraction: Float, color: Color) {
            val w = size.width * fraction
            val x = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width-w
            drawRect(color, Offset(x,0f), Size(w,size.height))
        }
        segment(projected,secondary)
        segment(earned.coerceAtMost(projected),primary)
    }
}

@Composable
fun Modifier.petalHighlight(value: Long?, duration: Int = PetalMotion.Progress): Modifier {
    val accent = androidx.compose.material3.MaterialTheme.colorScheme.primary
    val phase = remember { Animatable(1f) }
    var last by remember { mutableStateOf(value) }
    LaunchedEffect(value) {
        val previous = last
        last = value
        if (previous != null && value != null && value > previous) {
            phase.snapTo(0f)
            phase.animateTo(1f, tween(duration, easing = LinearEasing))
        } else phase.snapTo(1f)
    }
    return drawWithCache {
        val brush = Brush.radialGradient(listOf(accent.copy(alpha=.32f),Color.Transparent),
            center = size.center, radius = (size.minDimension * .5f).coerceAtLeast(1f))
        onDrawBehind {
            val fraction = phase.value
            if (fraction < 1f) drawRect(brush, alpha = 4f * fraction * (1f - fraction))
        }
    }
}
