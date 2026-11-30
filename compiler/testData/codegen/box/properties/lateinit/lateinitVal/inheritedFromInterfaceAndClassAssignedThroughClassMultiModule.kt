// LANGUAGE: +LateinitVals
// MODULE: lib
// FILE: lib.kt

interface Named {
    val value: String
}

open class Base {
    open lateinit val value: String
}

// MODULE: middle(lib)
// FILE: middle.kt

class Derived : Base(), Named

// MODULE: main(lib, middle)
// FILE: main.kt

fun assign(base: Base, value: String) {
    base.value = value
}

fun box(): String {
    val derived = Derived()
    assign(derived, "OK")
    val named: Named = derived
    return named.value
}
