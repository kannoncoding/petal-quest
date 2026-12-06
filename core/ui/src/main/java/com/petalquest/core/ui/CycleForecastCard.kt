package com.petalquest.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import java.time.format.DateTimeFormatter
import java.util.Locale

private val cycleEstimateDateFormat = DateTimeFormatter.ofPattern("yyyy MMMM, EEEE d", Locale.US)

@Composable
private fun EstimateSurface(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f
    val colors = if(dark) listOf(Color(0xFF662B50),Color(0xFF722C3F),Color(0xFF4C243D)) else listOf(Color(0xFFFFD9EB),Color(0xFFFFE8EC),Color(0xFFFFCAD9))
    val foreground = if(dark) Color(0xFFFFF1F6) else Color(0xFF661D3B)
    Surface(modifier,shape=MaterialTheme.shapes.large,color=Color.Transparent,contentColor=foreground) {
        Column(Modifier.background(Brush.linearGradient(colors)).border(1.dp,foreground.copy(alpha=.20f),MaterialTheme.shapes.large).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp),content=content)
    }
}

@Composable
private fun EstimateTitle() {
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(36.dp).background(LocalContentColor.current.copy(alpha=.12f),CircleShape).border(1.dp,LocalContentColor.current.copy(alpha=.35f),CircleShape),contentAlignment=Alignment.Center) {
            Text("!",style=MaterialTheme.typography.titleLarge)
        }
        Text("Next cycle estimate",Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
        Text("✦",style=MaterialTheme.typography.titleLarge)
    }
}

internal data class CycleEstimateDates(val start: String, val end: String)

internal fun cycleEstimateDates(result: CycleForecastResult?, unavailable: String = "Estimate unavailable"): CycleEstimateDates {
    if (result == null) return CycleEstimateDates(unavailable, unavailable)
    if (result.status == CycleForecastStatus.WINDOW_PASSED) return CycleEstimateDates("Estimate window passed", "Estimate window passed")
    val start = result.center ?: return CycleEstimateDates(if (result.status == CycleForecastStatus.INSUFFICIENT_HISTORY) "Not enough history" else "Estimate unavailable", "Estimate unavailable")
    return CycleEstimateDates(start.format(cycleEstimateDateFormat), result.expectedPeriodEnd?.format(cycleEstimateDateFormat) ?: "End date unavailable")
}

@Composable
fun CycleForecastCard(result: CycleForecastResult) = TeenCycleForecastBanner(result)

@Composable
fun TeenCycleForecastBanner(result: CycleForecastResult?, availability: String = "Estimate unavailable") {
    var open by remember { mutableStateOf(false) }
    EstimateSurface(Modifier.fillMaxWidth().clickable(role=Role.Button,onClickLabel="Open next cycle estimate") { open=true }) {
        EstimateTitle()
        Text(when {
            result == null -> availability
            result.status == CycleForecastStatus.WINDOW_PASSED -> "Estimate window passed · Tap for details"
            else -> "Tap to view your estimate"
        },style=MaterialTheme.typography.bodyMedium)
    }
    if(open) CycleEstimateDialog(result, availability) { open=false }
}

@Composable
private fun CycleEstimateDialog(result: CycleForecastResult?, availability: String, close: () -> Unit) {
    val dates = cycleEstimateDates(result, availability)
    Dialog(onDismissRequest=close) {
        EstimateSurface(Modifier.fillMaxWidth().heightIn(max=640.dp)) {
            Column(Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text("Next Cycle is estimated to start:",style=MaterialTheme.typography.titleMedium)
                Text(dates.start,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
                Text("and end by:",style=MaterialTheme.typography.titleMedium)
                Text(dates.end,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
            }
            TextButton(onClick=close,modifier=Modifier.align(Alignment.End).heightIn(min=48.dp),colors=ButtonDefaults.textButtonColors(contentColor=LocalContentColor.current)) { Text("Close") }
        }
    }
}
