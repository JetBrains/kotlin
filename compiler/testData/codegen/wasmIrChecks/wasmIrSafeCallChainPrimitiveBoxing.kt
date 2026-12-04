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

// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled=getOrBoxInt count=1 inFunction=chainOverChain

// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled=getOrBoxInt count=2 inFunction=chainOverChain2

// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled=getOrBoxInt count=1 inFunction=chainWithNullTermination

fun Any?.nullableHashCode(): Int =
    if (this === null) 0 else this.hashCode()

fun nullableCallChain(arg: Any?): Int? =
    arg?.hashCode()?.dec()?.inc()

fun nullableCallChainWithElvis(arg: Any?): Int =
    arg?.hashCode()?.dec()?.inc() ?: 42

class Box(val value: Int, val next: Box) {
    fun intOrNull(): Int? = value
}

fun Int.consume() { }

fun stmtChain(b: Box?) { b?.next?.value?.consume() }

fun stmtChainDiscard(b: Box?) { b?.next?.value?.inc() }

fun stmtChainNullable(b: Box?) { b?.intOrNull()?.inc()?.consume() }

class Box2(val value: Int)

fun chainOverChain(a: Box2?): Int? = (a?.value ?: 0).inc()

fun chainOverChain2(a: Box2?): Int? = (a?.value ?: 0)?.inc()

fun chainWithNullTermination(a: Int?): Int? = a?.inc() ?: null

fun box(): String {
    if (chainOverChain(Box2(42)) != 43) return "FAIL1"
    if (chainOverChain2(Box2(42)) != 43) return "FAIL2"
    if (chainWithNullTermination(42) != 43) return "FAIL3"
    if (chainWithNullTermination(null) != null) return "FAIL4"
    if (nullableCallChain(null) != null) return "FAIL5"
    if (nullableCallChainWithElvis(null) != 42) return "FAIL6"
    stmtChain(null)
    stmtChainDiscard(null)
    stmtChainNullable(null)
    return "OK"
}
