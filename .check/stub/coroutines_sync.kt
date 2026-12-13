package kotlinx.coroutines.sync

import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.InvocationKind
import kotlin.contracts.contract

interface Mutex {
    suspend fun lock(owner: Any? = null)
    fun unlock(owner: Any? = null)
}

@OptIn(ExperimentalContracts::class)
suspend inline fun <T> Mutex.withLock(owner: Any? = null, action: () -> T): T {
    contract { callsInPlace(action, InvocationKind.EXACTLY_ONCE) }
    return action()
}

fun Mutex(): Mutex = throw NotImplementedError()
