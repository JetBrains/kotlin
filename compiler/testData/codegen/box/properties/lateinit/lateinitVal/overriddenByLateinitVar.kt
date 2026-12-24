// LANGUAGE: +LateinitVals

open class Base {
    open lateinit val value: String

    fun read(): String = value
}

class Derived : Base() {
    override lateinit var value: String
}

fun box(): String {
    val base: Base = Derived()
    base.value = "first"
    if (base.read() != "first") return "FAIL: ${base.read()}"
    (base as Derived).value = "OK"
    return base.read()
}
