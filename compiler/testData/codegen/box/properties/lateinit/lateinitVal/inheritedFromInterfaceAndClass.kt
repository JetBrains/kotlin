// LANGUAGE: +LateinitVals
// IGNORE_BACKEND: ANY
// IGNORE_IR_DESERIALIZATION_TEST: ANY
// ^ KT-92128: The frontend reports `VAL_REASSIGNMENT` when the interface precedes the class in the supertype list.

interface Named {
    val value: String
}

open class Base {
    open lateinit val value: String
}

class Derived : Named, Base()

fun box(): String {
    val derived = Derived()
    derived.value = "OK"
    val named: Named = derived
    return named.value
}
