package com.krishna.piko.service

import java.util.concurrent.CopyOnWriteArrayList

object DownloadBus {
    data class State(
        val generation: Int,
        val modelId: String,
        val percent: Int,
        val label: String,
        val running: Boolean,
        val error: String? = null,
        val cancelled: Boolean = false,
    )

    @Volatile
    var state: State? = null
        private set

    private val listeners = CopyOnWriteArrayList<(State) -> Unit>()

    fun publish(next: State) {
        state = next
        listeners.forEach { it(next) }
    }

    fun listen(listener: (State) -> Unit): () -> Unit {
        listeners += listener
        state?.let(listener)
        return { listeners -= listener }
    }
}
