package com.letscode.buddy.calls

import com.letscode.buddy.core.CallRequest
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

data class CallSignal(val id: Long, val request: CallRequest)

/**
 * Glue between "something wants to ring the phone" (alarm receiver, notification
 * tap, buttons) and the single CallViewModel that drives the call UI.
 */
object CallCoordinator {
    private val counter = AtomicLong(0)
    private val _signal = MutableStateFlow<CallSignal?>(null)
    val signal: StateFlow<CallSignal?> = _signal.asStateFlow()

    private val _endRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val endRequests: SharedFlow<Unit> = _endRequests.asSharedFlow()

    fun ring(request: CallRequest) {
        _signal.value = CallSignal(counter.incrementAndGet(), request)
    }

    fun consume() {
        _signal.value = null
    }

    /** End the currently active (answered) call from a notification action. */
    fun requestEndActive() {
        _endRequests.tryEmit(Unit)
    }
}
