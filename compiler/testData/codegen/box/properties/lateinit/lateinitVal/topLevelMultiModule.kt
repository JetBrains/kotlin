// LANGUAGE: +LateinitVals
// MODULE: lib
// FILE: lib.kt

lateinit val value: String

// MODULE: main(lib)
// FILE: main.kt

fun box(): String {
    value = "OK"
    return value
}
