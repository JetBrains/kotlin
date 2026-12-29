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
    override var value: String = "initial"
}

fun box(): String {
    val base: Base = Derived()
    if (base.read() != "initial") return "FAIL: ${base.read()}"
    base.value = "OK"
    return base.read()
}
