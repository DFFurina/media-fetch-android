package kotlinx.coroutines

import kotlin.coroutines.Continuation
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

class _StubThrowable : Throwable()

class Dispatchers {
    companion object {
        val IO: CoroutineContext = EmptyCoroutineContext
        val Main: CoroutineContext = EmptyCoroutineContext
        val Default: CoroutineContext = EmptyCoroutineContext
        val Unconfined: CoroutineContext = EmptyCoroutineContext
    }
}

object GlobalScope

fun <T> runBlocking(block: suspend () -> T): T = throw _StubThrowable()

fun <T> CoroutineScope(block: suspend () -> T): T = throw _StubThrowable()

suspend fun delay(timeMillis: Long) {}

suspend fun <T> withContext(context: CoroutineContext, block: suspend () -> T): T = block()

fun <T> inlineSuspendContinuation(c: Continuation<T>): T = throw _StubThrowable()
