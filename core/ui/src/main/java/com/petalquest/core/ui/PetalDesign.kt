package com.petalquest.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class PetalRole { Teen, Parent }
enum class PetalStatusTone { Neutral, Pending, Success, Returned, Rejected, Health }
val LocalPetalRole = staticCompositionLocalOf { PetalRole.Teen }
private val LocalParentBluePalette = staticCompositionLocalOf { false }
val LocalPetalDarkTheme = staticCompositionLocalOf { false }
private val LocalThemeColors = staticCompositionLocalOf<ThemeColors?> { null }

@Composable
fun usesCustomPalette(): Boolean = LocalThemeColors.current != null

/** Phase 4 Figma semantic colors; light mode is the accessible companion palette. */
object PetalPalette {
    val Background = Color(0xFF101520)
    val Surface = Color(0xFF151E2D)
    val Card = Color(0xFF202C3F)
    val Text = Color(0xFFF5F7FC)
    val Muted = Color(0xFFB6C2D7)
    val Teen = Color(0xFFC2ACFF)
    val TeenTint = Color(0xFF302650)
    val Parent = Color(0xFFA5F3CE)
    val ParentTint = Color(0xFF14382F)
    val Pending = Color(0xFFFFDF93)
    val PendingTint = Color(0xFF40351F)
    val Health = Color(0xFFFFB9D1)
    val HealthTint = Color(0xFF402735)
    val Info = Color(0xFFACD9FF)
    val InfoTint = Color(0xFF21384E)
    val Border = Color(0xFF3E4D65)
}

// Static instances from the approved variable fonts keep exact weights on Android 7+.
private val inter = FontFamily(Font(R.font.inter_regular, FontWeight.Normal), Font(R.font.inter_semibold, FontWeight.SemiBold))
private val spaceGrotesk = FontFamily(Font(R.font.space_grotesk_bold, FontWeight.Bold))
private val chakra = FontFamily(Font(R.font.chakra_petch_semibold, FontWeight.SemiBold))

val PetalTypography = Typography(
    displayLarge = TextStyle(fontFamily = chakra, fontWeight = FontWeight.SemiBold, fontSize = 40.sp, lineHeight = 46.sp),
    displayMedium = TextStyle(fontFamily = chakra, fontWeight = FontWeight.SemiBold, fontSize = 30.sp, lineHeight = 36.sp),
    displaySmall = TextStyle(fontFamily = spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 36.sp),
    headlineLarge = TextStyle(fontFamily = spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 27.sp, lineHeight = 32.sp),
    headlineMedium = TextStyle(fontFamily = spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 27.sp, lineHeight = 32.sp),
    headlineSmall = TextStyle(fontFamily = spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp),
    titleLarge = TextStyle(fontFamily = spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 27.sp, lineHeight = 32.sp),
    titleMedium = TextStyle(fontFamily = inter, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 24.sp),
    titleSmall = TextStyle(fontFamily = inter, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = inter, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = inter, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = inter, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 19.sp),
    labelLarge = TextStyle(fontFamily = inter, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = inter, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 19.sp),
    labelSmall = TextStyle(fontFamily = inter, fontWeight = FontWeight.Normal, fontSize = 11.sp, lineHeight = 16.sp),
)

@Composable
fun PetalTheme(role: PetalRole = PetalRole.Teen, darkTheme: Boolean = preferredDarkTheme(), content: @Composable () -> Unit) {
    val parent = role == PetalRole.Parent
    val palette = preferredPalette(role)
    val bluePalette = parent && palette == "blue"
    val colors = remember(palette, darkTheme) { themeColors(palette, darkTheme) }
    val scheme = if (darkTheme) darkColorScheme(
        primary = if (parent) PetalPalette.Parent else PetalPalette.Teen,
        onPrimary = PetalPalette.Background,
        primaryContainer = if (parent) PetalPalette.ParentTint else PetalPalette.TeenTint,
        onPrimaryContainer = if (parent) PetalPalette.Parent else PetalPalette.Teen,
        secondary = PetalPalette.Pending, onSecondary = PetalPalette.Background,
        secondaryContainer = PetalPalette.Card, onSecondaryContainer = PetalPalette.Text,
        tertiary = PetalPalette.Health, onTertiary = PetalPalette.Background,
        background = PetalPalette.Background, onBackground = PetalPalette.Text,
        surface = PetalPalette.Surface, onSurface = PetalPalette.Text,
        surfaceVariant = PetalPalette.Card, onSurfaceVariant = PetalPalette.Muted,
        surfaceContainer = PetalPalette.Card, surfaceContainerLow = PetalPalette.Surface,
        surfaceContainerHigh = PetalPalette.Card, surfaceContainerHighest = PetalPalette.Card,
        outline = PetalPalette.Muted, outlineVariant = PetalPalette.Border,
        error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    ) else lightColorScheme(
        primary = if (parent) Color(0xFF176147) else Color(0xFF61418B), onPrimary = Color.White,
        primaryContainer = if (parent) Color(0xFFD8F5E6) else Color(0xFFEBDDFF),
        onPrimaryContainer = if (parent) Color(0xFF14382F) else Color(0xFF302650),
        secondary = Color(0xFF75540D), onSecondary = Color.White,
        secondaryContainer = Color(0xFFFFEAC0), onSecondaryContainer = Color(0xFF4B3500),
        tertiary = Color(0xFF8C365E), onTertiary = Color.White,
        background = Color(0xFFF7F7FC), onBackground = Color(0xFF182236),
        surface = Color(0xFFFEFBFF), onSurface = Color(0xFF182236),
        surfaceVariant = Color(0xFFEBEEF6), onSurfaceVariant = Color(0xFF46536B),
        surfaceContainer = Color(0xFFEBEEF6), surfaceContainerLow = Color(0xFFF2F3FA),
        surfaceContainerHigh = Color(0xFFE7EAF3), surfaceContainerHighest = Color(0xFFE2E6F0),
        outline = Color(0xFF69758B), outlineVariant = Color(0xFFC7CDDB),
    )
    val selectedScheme = if (colors != null) scheme.copy(
        primary = colors.primary, onPrimary = colors.onPrimary,
        primaryContainer = colors.container, onPrimaryContainer = scheme.onSurface,
        background = colors.background, surface = colors.surface,
        surfaceTint = colors.primary, surfaceVariant = colors.card,
        surfaceContainerLowest = colors.background, surfaceContainerLow = colors.surface,
        surfaceContainer = colors.card, surfaceContainerHigh = colors.card,
        surfaceContainerHighest = colors.card, surfaceDim = colors.surface,
        surfaceBright = colors.card, outlineVariant = colors.container,
        secondaryContainer = colors.container, onSecondaryContainer = scheme.onSurface,
    ) else if (!bluePalette) scheme else if (darkTheme) scheme.copy(
        primary = Color(0xFFB1CDFF),
        primaryContainer = Color(0xFF283B64),
        onPrimaryContainer = Color(0xFFD8E5FF),
    ) else scheme.copy(
        primary = Color(0xFF294D91),
        primaryContainer = Color(0xFFDAE6FF),
        onPrimaryContainer = Color(0xFF172F59),
    )
    CompositionLocalProvider(
        LocalPetalRole provides role, LocalParentBluePalette provides bluePalette,
        LocalPetalDarkTheme provides darkTheme, LocalThemeColors provides colors
    ) {
        MaterialTheme(colorScheme = selectedScheme, typography = PetalTypography,
            shapes = Shapes(extraSmall = RoundedCornerShape(4.dp), small = RoundedCornerShape(8.dp),
                medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(16.dp), extraLarge = RoundedCornerShape(24.dp)),
            content = content)
    }
}

@Composable
fun PetalScreenHeader(title: String, subtitle: String? = null, eyebrow: String? = null, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            eyebrow?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Text(title, color = LocalThemeColors.current?.primary ?: LocalContentColor.current,
                style = if (LocalPetalRole.current == PetalRole.Teen) MaterialTheme.typography.displayMedium else MaterialTheme.typography.headlineMedium)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        trailing()
    }
}

@Composable
fun PetalSectionCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.petalCardGradient().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            title?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
            content()
        }
    }
}

@Composable
fun PetalCard(
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
    colors: CardColors = CardDefaults.cardColors(),
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.petalCardSurface(shape, colors.containerColor),
        shape = shape,
        colors = colors.copy(containerColor = Color.Transparent),
        content = content,
    )
}

@Composable
fun PetalCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = MaterialTheme.shapes.medium,
    colors: CardColors = CardDefaults.cardColors(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val containerColor = if (enabled) colors.containerColor else colors.disabledContainerColor
    Card(
        onClick = onClick,
        modifier = modifier.petalCardSurface(shape, containerColor),
        enabled = enabled,
        shape = shape,
        colors = colors.copy(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
        content = content,
    )
}

@Composable
private fun Modifier.petalCardSurface(shape: Shape, containerColor: Color): Modifier =
    clip(shape).background(containerColor).petalCardGradient()

@Composable
fun Modifier.petalCardGradient(): Modifier {
    val dark = LocalPetalDarkTheme.current
    val teen = LocalPetalRole.current == PetalRole.Teen
    val bluePalette = LocalParentBluePalette.current
    val tint = when {
        bluePalette && dark -> Color(0xFF563F89)
        bluePalette -> Color(0xFFDFC6FF)
        dark && teen -> Color(0xFF583B83)
        dark -> Color(0xFF125747)
        teen -> Color(0xFFE0C5FF)
        else -> Color(0xFF76DBB3)
    }
    val endTint = if (bluePalette) {
        if (dark) Color(0xFF234C77).copy(alpha = .32f) else Color(0xFFB0D5FF).copy(alpha = .25f)
    } else tint.copy(alpha = 0f)
    val colors = LocalThemeColors.current?.gradient ?: listOf(tint.copy(alpha = if (dark) .56f else .37f), endTint)
    return drawWithCache {
        // CSS and Figma's 145° direction points down and right.
        val direction = Offset(0.5735764f, 0.819152f)
        val halfLength = (size.width * direction.x + size.height * direction.y) / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = direction * halfLength
        val brush = Brush.linearGradient(colors, start = center - radius, end = center + radius)
        onDrawBehind { drawRect(brush) }
    }
}

@Composable
fun PetalStatusBadge(text: String, tone: PetalStatusTone = PetalStatusTone.Neutral) {
    val color = petalStatusColor(tone)
    Surface(color = color.copy(alpha = .12f), contentColor = color, shape = RoundedCornerShape(8.dp)) {
        Text(text, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium)
    }
}

data class PetalNavItem(val key: String, val label: String, val iconRes: Int)

@Composable
fun PetalNavigationBar(
    items: List<PetalNavItem>,
    selectedKey: String,
    onSelect: (String) -> Unit,
) {
    val style = MaterialTheme.typography.labelSmall
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val widths = items.map { item ->
        with(density) {
            measurer.measure(item.label, style = style, maxLines = 1, softWrap = false)
                .size.width.toDp()
        }.plus(16.dp).coerceAtLeast(48.dp)
    }
    val scroll = rememberScrollState()
    Surface(color = MaterialTheme.colorScheme.surface) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().navigationBarsPadding()
                .padding(horizontal = 4.dp, vertical = 8.dp),
        ) {
            val spacing = 2.dp
            val equalWidth = if (items.isEmpty()) 0.dp
                else (maxWidth - spacing * (items.size - 1)) / items.size
            val fits = widths.all { it <= equalWidth }
            Row(
                Modifier.fillMaxWidth().selectableGroup()
                    .then(if (fits) Modifier else Modifier.horizontalScroll(scroll)),
                horizontalArrangement = Arrangement.spacedBy(spacing),
            ) {
                items.forEachIndexed { index, item ->
                    val selected = selectedKey == item.key
                    val teenQuests = LocalPetalRole.current == PetalRole.Teen && item.key == "Quests"
                    Surface(
                        modifier = if (fits) Modifier.weight(1f) else Modifier.width(widths[index]),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Column(
                            Modifier.selectable(selected, role = Role.Tab, onClick = { onSelect(item.key) })
                                .heightIn(min = 64.dp).padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                        ) {
                            Icon(
                                painterResource(if (teenQuests) R.drawable.pq_nav_sword else item.iconRes), contentDescription = null,
                                modifier = Modifier.size(22.dp),
                                tint = if (selected && teenQuests) Color.Unspecified
                                    else if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                item.label, style = style, maxLines = 1, softWrap = false,
                                textAlign = TextAlign.Center,
                                color = if (selected) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}


@Composable
fun PetalActionButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, secondary: Boolean = false) {
    if (secondary) OutlinedButton(onClick, modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = enabled,
        shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) { Text(text) }
    else Button(onClick, modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = enabled, shape = RoundedCornerShape(12.dp)) { Text(text) }
}

/** Muted outcomes independent of the role accent. */
@Composable
fun petalStatusColor(tone: PetalStatusTone): Color {
    val dark = LocalPetalDarkTheme.current
    return when (tone) {
        PetalStatusTone.Success -> if (dark) Color(0xFFA2CBAE) else Color(0xFF315E40)
        PetalStatusTone.Rejected -> if (dark) Color(0xFFD9A7A4) else Color(0xFF853E3B)
        PetalStatusTone.Returned -> if (dark) Color(0xFFE0B58E) else Color(0xFF85501F)
        PetalStatusTone.Pending -> MaterialTheme.colorScheme.secondary
        PetalStatusTone.Health -> MaterialTheme.colorScheme.tertiary
        PetalStatusTone.Neutral -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

fun petalStatusTone(status: String?): PetalStatusTone = when (status.orEmpty().lowercase().trim().replace(' ', '_')) {
    "approved", "confirmed", "completed", "finalized", "sealed", "granted", "fulfilled" -> PetalStatusTone.Success
    "rejected", "failed", "denied", "not_approved" -> PetalStatusTone.Rejected
    "returned", "returned_for_changes" -> PetalStatusTone.Returned
    "pending", "submitted", "pending_review", "requested", "awaiting_parent_review" -> PetalStatusTone.Pending
    else -> PetalStatusTone.Neutral
}

@Composable
fun PetalOptionalBadge() = PetalStatusBadge("\u2606 Optional", PetalStatusTone.Neutral)
