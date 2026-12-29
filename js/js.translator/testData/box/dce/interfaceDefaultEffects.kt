// ONLY_IR_DCE
// ENABLE_UNUSED_PROPERTY_DCE

var trace = ""

fun record(tag: String): Int {
    trace += tag
    return 0
}

interface Default {
    fun touch(): Int = record("I")
}

class Leaf : Default

fun interfaceCall(value: Leaf): Int = value.touch()

class InterfaceSink(value: Leaf) {
    val unused = interfaceCall(value)
}

fun box(): String {
    trace = ""
    InterfaceSink(Leaf())
    if (trace != "I") return "Interface default: $trace"
    return "OK"
}
