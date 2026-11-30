// LANGUAGE: +LateinitVals

open class Base {
    lateinit val value: String
        protected set
}

class Derived : Base() {
    fun initialize() {
        value = "OK"
    }
}

fun box(): String {
    val derived = Derived()
    derived.initialize()
    return derived.value
}
