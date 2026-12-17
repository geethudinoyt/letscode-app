package com.letscode.buddy.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Lets the AI Bridge notification ask the running UI to open the Bridge screen. */
object AiBridgeNavigation {
    private val _openSignal = MutableStateFlow(0L)
    val openSignal: StateFlow<Long> = _openSignal.asStateFlow()

    fun requestOpen() {
        _openSignal.value = _openSignal.value + 1L
    }
}
