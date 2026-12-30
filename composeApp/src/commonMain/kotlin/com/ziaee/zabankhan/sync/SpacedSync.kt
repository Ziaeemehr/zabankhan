package com.ziaee.zabankhan.sync

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * For frequent triggers such as a window gaining and losing focus: starts [sync] at least [gapMs] after the last one
 * ended. A request is never dropped, only delayed; requests made while one waits share it. Call from one thread.
 */
internal class SpacedSync(
    private val scope: CoroutineScope,
    private val gapMs: Long,
    private val now: () -> Long,
    private val lastEndedAtMs: () -> Long,
    private val sync: suspend () -> Unit,
) {
    private var job: Job? = null
    private var requested = false

    fun request() {
        requested = true
        if (job?.isActive == true) return
        job = scope.launch {
            while (requested) {
                // Another trigger may have synced during the wait.
                while (true) {
                    val left = lastEndedAtMs() + gapMs - now()
                    if (left <= 0) break
                    delay(left)
                }
                requested = false
                sync()
            }
        }
    }
}
