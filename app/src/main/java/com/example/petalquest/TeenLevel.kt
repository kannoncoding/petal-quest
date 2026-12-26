package com.example.petalquest

/** Count all activities so moving between Home and Cycle stays in one visit. */
internal class LevelVisits {
    private var started = 0
    private var dismissedFor: String? = null
    var visit = 1
        private set

    fun start() { started++ }
    fun stop(rotating: Boolean) {
        if (--started == 0 && !rotating) {
            visit++
            dismissedFor = null
        }
    }
    fun pending(owner: String) = dismissedFor != owner
    fun dismiss(owner: String) { dismissedFor = owner }
}

internal data class LevelQuest(val label: String, val current: Int, val target: Int) {
    init { require(target > 0) }
    val fraction get() = current.coerceIn(0, target).toFloat() / target
}

internal data class LevelPrize(val level: Int, val coins: Int, val badge: String?, val benefit: String?, val delivered: Boolean) {
    val description get() = listOfNotNull(
        coins.takeIf { it > 0 }?.let { "$it coins" }, badge, benefit
    ).joinToString(" · ")
    val symbol get() = when (level) {
        5 -> "🌹"
        10 -> "🔮"
        15 -> "🌙"
        20 -> "⭐"
        25 -> "🪷"
        30 -> "👑"
        35 -> "🪽"
        40 -> "🔥"
        45 -> "🌌"
        50 -> "♾️"
        else -> "🏅"
    }
}

internal data class TeenLevel(
    val level: Int, val best: Int, val rank: String, val next: LevelPrize?,
    val quests: List<LevelQuest>, val prizes: List<LevelPrize>
) {
    val badges get() = prizes.filter { it.badge != null }
    fun equipped(selected: Int) = badges.firstOrNull { it.level == selected }
    val progress get() = when {
        next == null -> 1f
        quests.isEmpty() -> 0f
        else -> quests.map { it.fraction }.average().toFloat()
    }
}

internal fun isNewPeak(previousBest: Int, confirmedBest: Int, current: Int): Boolean =
    previousBest >= 0 && confirmedBest > previousBest && current == confirmedBest
