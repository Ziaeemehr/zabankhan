package com.ziaee.zabankhan.backup

import com.ziaee.zabankhan.app.AppContainer
import com.ziaee.zabankhan.data.TextDocument
import com.ziaee.zabankhan.data.VocabEntry
import com.ziaee.zabankhan.data.VocabList

fun shouldShowSignInCard(
    configured: Boolean,
    connected: Boolean,
    hasSomethingToLose: Boolean,
    dismissals: Int,
    lastDismissedAtMs: Long,
    nowMs: Long,
): Boolean {
    if (!configured || connected || !hasSomethingToLose) return false
    val waitDays = when (dismissals) {
        0 -> return true
        1 -> 7uL
        2 -> 30uL
        else -> return false
    }
    // Measure the absolute difference without overflowing across clock extremes.
    val elapsedMs = maxOf(nowMs, lastDismissedAtMs).toULong() - minOf(nowMs, lastDismissedAtMs).toULong()
    return elapsedMs >= waitDays * 86_400_000uL
}

fun hasSomethingToLose(words: List<VocabEntry>, lists: List<VocabList>, texts: List<TextDocument>): Boolean {
    if (texts.any { text ->
        val key = text.externalKey
        key == null || (!key.startsWith("dataset:") && !key.startsWith("learning:"))
    }) return true
    val datasetListIds = lists.filter { it.datasetPackKey != null || it.datasetLesson != null }
        .map { it.id }.toSet()
    return words.count { it.listId !in datasetListIds } >= 10
}

suspend fun signInToDrive(container: AppContainer, drive: DriveAuth): Boolean {
    if (drive.accessToken() == null) return false
    container.driveSync?.onLocalChange()
    return true
}
