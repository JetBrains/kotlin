// LANGUAGE: +ContextParameters
// FILE: Context.kt
@file:OptIn(ExperimentalContracts::class)

import kotlin.contracts.*

inline fun <T, R> context(with: T, block: context(T) () -> R): R {
    contract {
        callsInPlace(block, InvocationKind.EXACTLY_ONCE)
        returnsResultOf(block)
    }
    return block(with)
}

inline fun <A, B, R> context(a: A, b: B, block: context(A, B) () -> R): R {
    contract {
        callsInPlace(block, InvocationKind.EXACTLY_ONCE)
        returnsResultOf(block)
    }
    return block(a, b)
}

context(context: A)
inline fun <A> contextOf(): A = context
