// ISSUE: KT-92201

// MODULE: lib
// FILE: lib.kt

inline value class LibraryV(val x: Int)

@Suppress("NOTHING_TO_INLINE")
inline fun innerFactory(start: LibraryV): () -> LibraryV {
    var v = start
    return { val old = v; v = LibraryV(v.x + 12); old }
}

@Suppress("NOTHING_TO_INLINE")
inline fun outerFactory(start: LibraryV): () -> LibraryV = innerFactory(start)

fun libraryControl(): String {
    val f = outerFactory(LibraryV(7))
    val first = f().x
    if (first != 7) return "library first: $first"
    val second = f().x
    if (second != 19) return "library second: $second"
    return "OK"
}

// MODULE: main(lib)
// FILE: main.kt

// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled="kotlin.internal.SharedVariableBoxInt.<init>" inFunction=fromSerialized count=1
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled="kotlin.internal.SharedVariableBox.<init>" inFunction=fromSerialized
fun fromSerialized(): String {
    val f = outerFactory(LibraryV(7))
    val first = f().x
    if (first != 7) return "serialized first: $first"
    val second = f().x
    if (second != 19) return "serialized second: $second"
    return "OK"
}

fun box(): String {
    fromSerialized().let { if (it != "OK") return it }
    return libraryControl()
}
