package com.halotap.app.escalation

import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

/**
 * Runs a suspending test body without kotlinx-coroutines. Only for bodies that never really
 * suspend; the [check] fails rather than passing vacuously if one does.
 */
internal fun runTest(block: suspend () -> Unit) {
    var completed = false
    var failure: Throwable? = null

    block.startCoroutine(
        Continuation(EmptyCoroutineContext) { result ->
            completed = true
            failure = result.exceptionOrNull()
        },
    )

    check(completed) {
        "The test body actually suspended; this runner only drives bodies that complete eagerly."
    }
    failure?.let { throw it }
}
