// LANGUAGE: +LateinitVals

open class Base {
    lateinit val value: String

    fun read(): String = value
}

class Derived : Base()

fun box(): String {
    val derived = Derived()
    derived.value = "OK"
    return derived.read()
}
