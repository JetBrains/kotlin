// LANGUAGE: +LateinitVals
// MODULE: lib
// FILE: lib.kt

open class Base {
    open lateinit val value: String

    fun read(): String = value
}

// MODULE: main(lib)
// FILE: main.kt

class Derived : Base() {
    override lateinit val value: String
}

fun box(): String {
    val base: Base = Derived()
    base.value = "OK"
    return base.read()
}
