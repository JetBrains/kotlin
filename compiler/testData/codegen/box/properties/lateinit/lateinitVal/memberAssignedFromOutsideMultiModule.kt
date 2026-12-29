// LANGUAGE: +LateinitVals
// MODULE: lib
// FILE: lib.kt

class Holder {
    lateinit val value: String
}

// MODULE: main(lib)
// FILE: main.kt

fun box(): String {
    val holder = Holder()
    holder.value = "OK"
    return holder.value
}
