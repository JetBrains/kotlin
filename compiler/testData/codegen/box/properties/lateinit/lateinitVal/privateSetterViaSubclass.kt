// LANGUAGE: +LateinitVals

open class Base {
    lateinit val value: String
        private set

    protected fun assign(newValue: String) {
        value = newValue
    }
}

class Derived : Base() {
    fun initialize() {
        assign("OK")
    }
}

fun box(): String {
    val derived = Derived()
    derived.initialize()
    return derived.value
}
