// TARGET_BACKEND: WASM
// ISSUE: KT-86965

// MODULE: lib
// FILE: lib.kt

@Suppress("NOTHING_TO_INLINE")
inline fun innerHash(key: Any?): Int {
    val h = key.hashCode() * -0x3361d2af
    return h xor (h shl 16)
}

@Suppress("NOTHING_TO_INLINE")
inline fun outerHash(key: Any?): Int = innerHash(key)

// MODULE: main(lib)
// FILE: main.kt


// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled=getOrBoxInt inFunction=boxedIntControl count=1
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled=getOrBoxInt inFunction=computeHash

fun boxedIntControl(value: Int): Any = value

fun computeHash(key: Any?): Int = outerHash(key)

class HashCode7 {
    override fun hashCode(): Int = 7
}

fun box(): String {
    if (boxedIntControl(1000) != 1000) return "Fail boxing control"
    if (computeHash(null) != 0) return "Fail serialized inline hash: null"
    if (computeHash(HashCode7()) != -1520157385) return "Fail serialized inline hash: non-null"
    return "OK"
}
