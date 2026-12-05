// LANGUAGE: +LateinitVals
// MODULE: lib
// FILE: lib.kt

open class Base {
    lateinit val value: String

    fun read(): String = value
}

// MODULE: main(lib)
// FILE: main.kt

class Derived : Base()

fun box(): String {
    val derived = Derived()
    derived.value = "OK"
    return derived.read()
}
