package com.synthesis.data.repository
import kotlinx.coroutines.*
fun main() = runBlocking {
    check(runCatchingPreservingCancellation { 42 }.getOrThrow() == 42)
    check(runCatchingPreservingCancellation { error("failure") }.isFailure)
    try { runCatchingPreservingCancellation { throw CancellationException("cancel") }; error("swallowed") } catch (_: CancellationException) {}
    val job = launch { runCatchingPreservingCancellation { awaitCancellation() }; error("continued") }
    yield(); job.cancelAndJoin(); check(job.isCancelled)
    try { runCatchingPreservingCancellation { throw AssertionError("fatal") }; error("swallowed") } catch (_: AssertionError) {}
    println("5/5 PASS")
}
