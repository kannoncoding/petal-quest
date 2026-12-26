package com.petalquest.parent

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

/** Original artwork from Figma P / LAUNCH, using the Teen app's brand-launch behavior. */
@Composable
internal fun ParentBrandLaunchScreen(onComplete: (() -> Unit)? = null) {
    // Resolve both images before starting either visible stage's timer.
    val petalPainter = painterResource(R.drawable.petal_quest_parent_launch_art)
    val catPainter = if (onComplete != null) painterResource(R.drawable.cat_launch_art) else null
    var showingCat by rememberSaveable { mutableStateOf(true) }
    val complete by rememberUpdatedState(onComplete)
    if (onComplete != null) {
        LaunchedEffect(showingCat) {
            withFrameNanos { }
            delay(com.petalquest.core.ui.PetalMotion.BrandHold)
            if (showingCat) showingCat = false else complete?.invoke()
        }
    }
    val launch = if (onComplete == null) Modifier else Modifier.clickable(
        interactionSource = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
        indication = null, onClickLabel = "Skip intro", onClick = onComplete)
    if (catPainter != null && showingCat) {
        BoxWithConstraints(launch.fillMaxSize().background(Color(0xFF000904))) {
            Image(
                painter = catPainter,
                contentDescription = "CAT",
                contentScale = if (maxWidth > maxHeight || maxWidth / maxHeight < 0.40f) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        return
    }
    BoxWithConstraints(
        modifier = launch.fillMaxSize().background(Color(0xFF101520))
            .safeDrawingPadding().padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        val logoSize = minOf(maxWidth, maxHeight, 342.dp)
        Image(
            painter = petalPainter,
            contentDescription = "Petal Quest Parents Version",
            contentScale = ContentScale.Fit,
            modifier = Modifier.width(logoSize).aspectRatio(1f)
        )
    }
}
