// LANGUAGE: +LateinitVals
// MODULE: lib
// FILE: lib.kt

class Holder {
    lateinit val value: String
}

inline fun initialize(holder: Holder, value: String) {
    holder.value = value
}

// MODULE: main(lib)
// FILE: main.kt

fun box(): String {
    val holder = Holder()
    initialize(holder, "OK")
    return holder.value
}
