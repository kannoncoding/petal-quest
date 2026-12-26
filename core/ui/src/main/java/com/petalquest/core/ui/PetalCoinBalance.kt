package com.petalquest.core.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private enum class CoinRank(val label: String, val sprite: Int) {
    Base("Base", R.drawable.pq_coin_base),
    Silver("Silver", R.drawable.pq_coin_silver),
    Gold("Gold", R.drawable.pq_coin_gold),
    Ruby("Ruby", R.drawable.pq_coin_ruby),
    Sapphire("Sapphire", R.drawable.pq_coin_sapphire),
    Emerald("Emerald", R.drawable.pq_coin_emerald),
    Diamond("Diamond", R.drawable.pq_coin_diamond),
}

private fun coinRank(coins: Long): CoinRank = when {
    coins < 100L -> CoinRank.Base
    coins < 500L -> CoinRank.Silver
    coins < 1000L -> CoinRank.Gold
    coins < 2500L -> CoinRank.Ruby
    coins < 5000L -> CoinRank.Sapphire
    coins < 10000L -> CoinRank.Emerald
    else -> CoinRank.Diamond
}

/** Ranks the available balance independently of lifetime earned XP. */
fun trackerCoinRank(coins: Long): String = coinRank(coins).label

@Composable
fun PetalCoinRankArt(coins: Long, modifier: Modifier = Modifier) {
    val rank = coinRank(coins)
    CoinSprite(rank, "${rank.label} coin rank", modifier)
}

@Composable
private fun CoinSprite(rank: CoinRank, description: String?, modifier: Modifier) {
    Image(
        painterResource(rank.sprite),
        contentDescription = description,
        modifier = modifier,
        contentScale = ContentScale.Fit,
    )
}

@Composable
fun PetalCoinBalance(label: String, coins: Long?, onOpenRewards: () -> Unit) {
    val rank = coins?.let(::coinRank)
    val largeText = LocalDensity.current.fontScale >= 1.3f
    val colors = MaterialTheme.colorScheme
    val amountStyle = if (LocalPetalRole.current == PetalRole.Teen) {
        MaterialTheme.typography.displayMedium
    } else {
        MaterialTheme.typography.headlineMedium
    }
    val source = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Surface(
        interactionSource = source,
        onClick = onOpenRewards,
        modifier = Modifier.fillMaxWidth().petalPress(source).glassRim(androidx.compose.foundation.shape.RoundedCornerShape(24.dp)),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
        color = colors.primaryContainer.copy(alpha=.62f),
    ) {
        Row(
            Modifier.fillMaxWidth().petalCardGradient().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            rank?.let { CoinSprite(it, null, Modifier.size(44.dp).petalHighlight(coins)) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(label, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                if (coins == null) {
                    Text("Awaiting confirmed balance", style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(
                        "$coins coins",
                        style = amountStyle.copy(fontSize = 26.sp, lineHeight = 36.sp),
                        color = colors.primary,
                    )
                }
                if (largeText && rank != null) {
                    Text(rank.label, style = MaterialTheme.typography.labelMedium, color = colors.primary)
                }
            }
            if (!largeText && rank != null) {
                Text(rank.label, style = MaterialTheme.typography.labelMedium, color = colors.primary)
            }
        }
    }
}
