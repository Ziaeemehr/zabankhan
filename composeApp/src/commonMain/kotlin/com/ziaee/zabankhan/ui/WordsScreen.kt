package com.ziaee.zabankhan.ui

import androidx.compose.runtime.Composable
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.data.AppSettings

@Composable
fun WordsScreen(
    vm: AppViewModel,
    settings: AppSettings,
    onOpenDataset: () -> Unit,
    onBrowseCards: () -> Unit,
    onOpenReview: (Long) -> Unit,
) = androidx.compose.runtime.key(settings.learningLang) {
    VocabListScreen(vm, settings, onBack = {}, onOpenReview = onOpenReview,
        onOpenDataset = onOpenDataset, onBrowseCards = onBrowseCards, asTab = true)
}

sealed interface WordsDueBucket {
    data object Learned : WordsDueBucket
    data object Today : WordsDueBucket
    data class InDays(val days: Long) : WordsDueBucket
}

fun wordsDueBucket(nextReviewAtMs: Long, nowMs: Long, learned: Boolean = false): WordsDueBucket {
    if (learned) return WordsDueBucket.Learned
    if (nextReviewAtMs <= nowMs) return WordsDueBucket.Today
    val days = kotlin.math.ceil((nextReviewAtMs - nowMs).toDouble() / 86_400_000.0).toLong()
    return WordsDueBucket.InDays(days.coerceAtLeast(1))
}
