// LANGUAGE: +LateinitVals

interface Named {
    val value: String
}

open class Base {
    open lateinit val value: String
}

class Derived : Base(), Named

fun assign(base: Base, value: String) {
    base.value = value
}

fun box(): String {
    val derived = Derived()
    assign(derived, "OK")
    val named: Named = derived
    return named.value
}
