// KIND: STANDALONE
// MODULE: SuspendOperators
// FILE: suspend_operators.kt

import kotlinx.coroutines.delay

// KT-92017: `suspend` operators are exported as `async throws`; Swift only allows effectful accessors on read-only subscripts.

class SuspendGetter {
    suspend operator fun get(index: Int): String {
        delay(1)
        return "item$index"
    }
}

class SuspendGetterWithSetter {
    private val items = mutableMapOf<Int, String>()

    suspend operator fun get(index: Int): String {
        delay(1)
        return items[index] ?: error("no item at $index")
    }

    operator fun set(index: Int, value: String) {
        items[index] = value
    }
}

class SuspendArithmetic(val value: Int) {
    suspend operator fun plus(other: SuspendArithmetic): SuspendArithmetic {
        delay(1)
        return SuspendArithmetic(value + other.value)
    }

    suspend operator fun compareTo(other: SuspendArithmetic): Int {
        delay(1)
        return value.compareTo(other.value)
    }
}

interface SuspendDefaultIndexed {
    suspend operator fun get(index: Int): String {
        delay(1)
        return "default$index"
    }
}

class SuspendDefaultIndexedImpl : SuspendDefaultIndexed
