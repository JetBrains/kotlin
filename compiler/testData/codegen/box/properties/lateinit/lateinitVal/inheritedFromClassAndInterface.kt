// LANGUAGE: +LateinitVals

interface Named {
    val value: String
}

open class Base {
    open lateinit val value: String
}

class Derived : Base(), Named

fun box(): String {
    val derived = Derived()
    derived.value = "OK"
    val named: Named = derived
    return named.value
}
