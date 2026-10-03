package com.workoutwarden

import kotlinx.coroutines.CoroutineDispatcher
import kotlin.coroutines.CoroutineContext

/** Runs dispatched blocks newest-first when drained — the worst order a thread pool may
 * legally pick. Jobs that wait for each other can't be reordered by it; independent ones
 * are, which turns ordering races into deterministic test failures. Nothing runs until
 * [drain], so a test can also act "while" a DB job is still pending. */
class LifoDispatcher : CoroutineDispatcher() {
    private val queue = ArrayDeque<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        synchronized(queue) { queue.addLast(block) }
    }

    fun drain() {
        while (true) (synchronized(queue) { queue.removeLastOrNull() } ?: return).run()
    }
}
