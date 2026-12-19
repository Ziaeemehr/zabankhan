package com.ziaee.zabankhan.watch

/** Category that fits the local hour: news in the morning, lessons by day, documentaries in the evening, films at night. */
fun categoryForHour(hour: Int): String = when (hour) {
    in 5..10 -> "news"
    in 11..16 -> "education"
    in 17..21 -> "documentaries"
    else -> "films"
}

private fun levelRank(level: String?): Int? = level?.take(2)?.let { listOf("A1", "A2", "B1", "B2", "C1", "C2").indexOf(it) }?.takeIf { it >= 0 }

/**
 * Ranks channels by the local hour's category (+2), channels already watched (+3, more for repeats) and
 * closeness of their level to the average level of the watched channels (+1). Needs no network or model.
 */
fun suggestChannels(channels: List<VideoChannel>, recent: List<RecentVideo>, hour: Int, limit: Int = 3): List<VideoChannel> {
    val watched = recent.groupingBy { it.channel }.eachCount()
    val watchedLevels = channels.filter { it.title in watched }.mapNotNull { levelRank(it.level) }
    val userLevel = watchedLevels.takeIf { it.isNotEmpty() }?.average()
    val category = categoryForHour(hour)
    fun score(c: VideoChannel): Double {
        var s = 0.0
        if (c.category == category) s += 2
        s += (watched[c.title] ?: 0).coerceAtMost(3).let { if (it > 0) 2.0 + it else 0.0 }
        val rank = levelRank(c.level)
        if (userLevel != null && rank != null && kotlin.math.abs(rank - userLevel) <= 1.0) s += 1
        return s
    }
    return channels.map { it to score(it) }.filter { it.second > 0 }.sortedByDescending { it.second }.take(limit).map { it.first }
}
