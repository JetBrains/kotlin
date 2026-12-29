// LANGUAGE: +LateinitVals

open class Base {
    open val value: String
        get() = "base"
}

class Derived : Base() {
    override lateinit val value: String
}

fun box(): String {
    val derived = Derived()
    derived.value = "OK"
    val base: Base = derived
    return base.value
}
