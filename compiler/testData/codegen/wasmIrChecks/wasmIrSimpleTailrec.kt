// TARGET_BACKEND: WASM

// WASM_CHECK_INSTRUCTION_IN_FUNCTION: instruction=loop inFunction=tailrecFun
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled=tailrecFun inFunction=tailrecFun

class SomeClass(val next: SomeClass?)

var result = 0

private tailrec fun tailrecFun(current: SomeClass): SomeClass? {
    return when (val next = current.next) {
        null -> null
        else -> {
            result++
            tailrecFun(next)
        }
    }
}

fun box(): String {
    tailrecFun(SomeClass(SomeClass(SomeClass(null))))
    return if (result == 2) "OK" else "FAIL $result"
}
