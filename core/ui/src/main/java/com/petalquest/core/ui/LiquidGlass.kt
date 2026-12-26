package com.petalquest.core.ui

import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val glide = PetalMotion.Lens

@Composable
fun Modifier.petalAmbient(): Modifier {
    val base = MaterialTheme.colorScheme.background
    val dark = LocalPetalDarkTheme.current
    val palette = preferredPalette(LocalPetalRole.current)
    val tones = remember(palette) { paletteSwatch(palette) }
    val first = tones[if (tones.size >= 4) 2 else 0]
    val last = tones[if (tones.size == 4) 1 else if (tones.size >= 5) 3 else 1]
    val flowers = androidx.compose.ui.res.painterResource(R.drawable.pq_flower_backdrop)
    val muted = remember {
        val matrix = androidx.compose.ui.graphics.ColorMatrix()
        matrix.setToSaturation(.76f)
        for (row in 0..2) for (column in 0..2) {
            matrix[row, column] = matrix[row, column] * .78f
        }
        androidx.compose.ui.graphics.ColorFilter.colorMatrix(matrix)
    }
    return background(base).drawWithCache {
        val alpha = if (dark) .37f else .24f
        fun glow(color: Color, x: Float, y: Float) = Brush.radialGradient(
            listOf(color.copy(alpha = alpha),color.copy(alpha = 0f)),
            Offset(size.width*x,size.height*y),size.minDimension*.88f + 1f)
        val top = glow(first,.04f,.15f)
        val side = glow(last,.98f,.45f)
        val bottom = glow(first,.43f,1.03f)
        onDrawBehind {
            drawRect(top)
            drawRect(side)
            drawRect(bottom)
            val width = minOf(size.width, size.height * .62f)
            val height = minOf(size.height, width * 2.35f)
            val bounds = androidx.compose.ui.geometry.Size(width, height)
            fun drawFlowers() = with(flowers) {
                draw(bounds, alpha = if (dark) .24f else .18f, colorFilter = muted)
            }
            if (width == size.width && height == size.height) {
                drawFlowers()
            } else {
                // Anchor the floral corners on wide and tall displays
                run {
                    clipRect(bottom = height * .31f) {
                        translate(left = size.width - width) { drawFlowers() }
                    }
                    clipRect(top = size.height - height * .69f) {
                        translate(top = size.height - height) { drawFlowers() }
                    }
                }
            }
        }
    }
}

// Animate the new content without composing the outgoing screen twice
@Composable
fun Modifier.petalArrival(destination: String): Modifier {
    val phase = remember { Animatable(1f) }
    var previous by remember { mutableStateOf(destination) }
    LaunchedEffect(destination) {
        if (previous != destination) {
            previous = destination
            phase.snapTo(0f)
            phase.animateTo(1f,tween(PetalMotion.Arrival, easing = LinearOutSlowInEasing))
        }
    }
    return graphicsLayer {
        alpha = .88f + .12f * phase.value
        translationY = PetalMotion.TravelDp.dp.toPx() * (1f - phase.value)
    }
}

@Composable
internal fun Modifier.glassRim(shape: Shape, lens: Boolean = false): Modifier {
    val dark = LocalPetalDarkTheme.current
    val edge = if (dark) Color.White else MaterialTheme.colorScheme.primary
    return clip(shape).border(1.dp,Brush.linearGradient(listOf(
        edge.copy(alpha = if (lens) .64f else .32f), edge.copy(alpha = .06f),
        edge.copy(alpha = if (lens) .42f else .17f))),shape)
}

@Composable
fun PetalNavigationBar(items: List<PetalNavItem>, selectedKey: String, onSelect: (String) -> Unit) {
    if (items.isEmpty()) return
    val style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp,letterSpacing = 0.sp)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    val dark = LocalPetalDarkTheme.current
    val pill = RoundedCornerShape(50)
    val scroll = rememberScrollState()
    val active = items.indexOfFirst { it.key == selectedKey }
    val tick = petalSelectionFeedback()
    val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
    val minimum = remember(items, style, density, measurer) { items.map { item ->
        with(density) { measurer.measure(item.label,style = style,softWrap = false).size.width.toDp() }
            .plus(8.dp).coerceAtLeast(50.dp)
    } }
    BoxWithConstraints(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal=10.dp,vertical=8.dp)
        .glassRim(pill).background(colors.surface.copy(alpha=if(dark) .75f else .84f))
        .background(Brush.linearGradient(listOf(colors.primary.copy(alpha=.14f),Color.Transparent,colors.primary.copy(alpha=.09f))))
        .padding(5.dp)) {
        val equal = maxWidth / items.size
        val widths = if (minimum.all { it <= equal }) List(items.size) { equal }
            else minimum.map { it + ((maxWidth - minimum.fold(0.dp){a,b -> a+b})/items.size).coerceAtLeast(0.dp) }
        val start = widths.take(active.coerceAtLeast(0)).fold(0.dp){a,b -> a+b}
        val target = widths.getOrNull(active) ?: equal
        val left by animateDpAsState(start,tween(glide,easing=FastOutSlowInEasing),label="Lens position")
        val width by animateDpAsState(target,tween(glide),label="Lens width")
        val viewport = maxWidth
        LaunchedEffect(active,start,viewport,scroll.maxValue) {
            if(active >= 0 && scroll.maxValue > 0) scroll.animateScrollTo(
                with(density){ (start + target/2 - viewport/2).roundToPx() }.coerceIn(0,scroll.maxValue),tween(glide))
        }
        Box(Modifier.fillMaxWidth().horizontalScroll(scroll)) {
            if(active >= 0) Box(Modifier.matchParentSize().drawWithCache {
                val radius = (size.height / 2).coerceAtLeast(1f)
                val accent = colors.primary
                val halo = Brush.radialGradient(listOf(accent.copy(alpha=.22f),Color.Transparent),
                    Offset.Zero,radius*1.65f)
                onDrawBehind {
                    val w = width.toPx()
                    val x = left.toPx()
                    val centerX = if(layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr) x+w/2 else size.width-x-w/2
                    translate(centerX, radius) { drawCircle(halo,radius*1.65f,Offset.Zero) }
                }
            })
            Row(Modifier.selectableGroup(),verticalAlignment=Alignment.CenterVertically) {
                items.forEachIndexed { index,item ->
                    val selected = index == active
                    val scale by animateFloatAsState(if(selected) PetalMotion.SelectedScale else 1f,tween(PetalMotion.Selection),label="Tab icon")
                    val source = remember(item.key) { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    Column(Modifier.width(widths[index]).petalPress(source).selectable(selected=selected,
                        interactionSource=source,indication=null,role=Role.Tab,onClick={
                            if (!selected) tick()
                            onSelect(item.key)
                        })
                        .heightIn(min=64.dp).padding(vertical=6.dp),
                        horizontalAlignment=Alignment.CenterHorizontally,
                        verticalArrangement=Arrangement.spacedBy(4.dp,Alignment.CenterVertically)) {
                        Icon(painterResource(item.iconRes),null,Modifier.size(23.dp).graphicsLayer {scaleX=scale;scaleY=scale},
                            tint=if(selected) colors.primary else colors.onSurface)
                        Text(item.label,style=style,maxLines=1,softWrap=false,color=colors.onSurface)
                    }
                }
            }
            if(active >= 0) Box(Modifier.matchParentSize()) {
                Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(left.roundToPx(),0) }
                    .width(target).fillMaxHeight().graphicsLayer {
                        transformOrigin = TransformOrigin(if (direction == androidx.compose.ui.unit.LayoutDirection.Ltr) 0f else 1f, .5f)
                        scaleX = width.value / target.value.coerceAtLeast(1f)
                    }.glassRim(pill,true)
                    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha=.23f),
                        colors.primary.copy(alpha=.06f),Color.Transparent,colors.primary.copy(alpha=.17f))))) {
                    Box(Modifier.align(Alignment.TopCenter).fillMaxWidth(.52f).height(2.dp)
                        .background(Brush.horizontalGradient(listOf(Color.Transparent,Color.White.copy(alpha=.8f),Color.Transparent))))
                }
            }
        }
    }
}

@Composable
fun GlassPortrait(label: String, score: Int, completed: Int?, crying: Boolean, detail: String? = null, evolve: Boolean = false) {
    val stage = if (evolve && !crying) natalieStage(score, completed, false).toLong() else null
    val color = MaterialTheme.colorScheme
    val large = LocalDensity.current.fontScale > 1.28f
    BoxWithConstraints(Modifier.fillMaxWidth().glassRim(RoundedCornerShape(24.dp)).petalCardGradient()) {
        val stacked = large || maxWidth < 270.dp
        Image(painterResource(R.drawable.pq_floral),null,Modifier.matchParentSize(),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,alpha=.30f,colorFilter=floralFilter)
        Column(Modifier.fillMaxWidth(if(stacked) 1f else .49f).heightIn(min=if(stacked) 0.dp else 235.dp)
            .padding(start=16.dp,top=18.dp,bottom=16.dp),verticalArrangement=Arrangement.spacedBy(9.dp,Alignment.CenterVertically)) {
            Text(label,style=MaterialTheme.typography.labelMedium,color=color.primary)
            Text(score.toString(),style=MaterialTheme.typography.displayLarge.copy(fontSize=50.sp,
                fontWeight=androidx.compose.ui.text.font.FontWeight.Bold),color=color.onSurface)
            Text("/ 100",style=MaterialTheme.typography.titleMedium)
            detail?.let { Text(it,style=MaterialTheme.typography.bodySmall) }
            if(stacked) NatalieSprite(score,completed,crying,Modifier.fillMaxWidth().height(228.dp).petalHighlight(stage,PetalMotion.Evolution),floral=false)
        }
        if(!stacked) NatalieSprite(score,completed,crying,Modifier.align(Alignment.CenterEnd).fillMaxWidth(.53f).height(229.dp).petalHighlight(stage,PetalMotion.Evolution),floral=false)
    }
}
