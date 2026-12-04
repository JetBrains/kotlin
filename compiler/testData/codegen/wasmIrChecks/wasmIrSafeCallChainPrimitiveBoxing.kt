// TARGET_BACKEND: WASM

// Please verify that test has at least one verification of Int boxing, owtherwise we cannot ensure that boxing check is still works

// WASM_COUNT_INSTRUCTION_IN_FUNCTION: instruction=ref.is_null inFunction=nullableCallChain count=1
// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled=getOrBoxInt inFunction=nullableCallChain count=1

// WASM_COUNT_INSTRUCTION_IN_FUNCTION: instruction=ref.is_null inFunction=nullableCallChainWithElvis count=1
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled=getOrBoxInt inFunction=nullableCallChainWithElvis

// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled=getOrBoxInt inFunction=stmtChain
// WASM_COUNT_INSTRUCTION_IN_FUNCTION: instruction=ref.is_null inFunction=stmtChain count=1

// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled=getOrBoxInt inFunction=stmtChainDiscard
// WASM_COUNT_INSTRUCTION_IN_FUNCTION: instruction=ref.is_null inFunction=stmtChainDiscard count=1

// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled=getOrBoxInt inFunction=stmtChainNullable
// WASM_COUNT_INSTRUCTION_IN_FUNCTION: instruction=ref.is_null inFunction=stmtChainNullable count=2

fun Any?.nullableHashCode(): Int =
    if (this === null) 0 else this.hashCode()

fun nullableCallChain(arg: Any?): Int? =
    arg?.hashCode()?.dec()?.inc()

fun nullableCallChainWithElvis(arg: Any?): Int =
    arg?.hashCode()?.dec()?.inc() ?: 42

class Box(val value: Int, val next: Box) {
    fun intOrNull(): Int? = value
}

fun Int.consume() {}

fun stmtChain(b: Box?) { b?.next?.value?.consume() }

fun stmtChainDiscard(b: Box?) { b?.next?.value?.inc() }

fun stmtChainNullable(b: Box?) { b?.intOrNull()?.inc()?.consume() }

fun box(): String {
    nullableCallChain(null)
    nullableCallChainWithElvis(null)
    stmtChain(null)
    stmtChainDiscard(null)
    stmtChainNullable(null)
    return "OK"
}
