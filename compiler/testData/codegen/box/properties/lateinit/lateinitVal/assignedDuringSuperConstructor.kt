// LANGUAGE: +LateinitVals

abstract class Base {
    init {
        initialize()
    }

    abstract fun initialize()
}

class Derived : Base() {
    lateinit val value: String

    override fun initialize() {
        value = "OK"
    }
}

fun box(): String = Derived().value
