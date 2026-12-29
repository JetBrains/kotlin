// LANGUAGE: +LateinitVals

open class Base {
    open lateinit val value: String

    fun read(): String = value
}

class Derived : Base() {
    override var value: String = "initial"
}

fun box(): String {
    val base: Base = Derived()
    if (base.read() != "initial") return "FAIL: ${base.read()}"
    base.value = "OK"
    return base.read()
}
