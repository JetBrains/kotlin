// LANGUAGE: +LateinitVals

open class Base {
    open lateinit val value: String

    fun read(): String = value
}

class Derived : Base() {
    override lateinit val value: String
}

fun box(): String {
    val base: Base = Derived()
    base.value = "OK"
    return base.read()
}
