// TARGET_BACKEND: JS_IR, JS_IR_ES6
// ES_MODULES
// KJS_WITH_FULL_RUNTIME
// PROPERTY_LAZY_INITIALIZATION

// FILE: state.kt
var initializationTrace = ""

fun recordInitialization(value: String): String {
    initializationTrace += value
    return value
}

fun recordUnit(value: String) {
    initializationTrace += value
}

fun chooseFirst(): Boolean = true

fun userUnitValue(chooseUnit: Boolean): Any {
    if (chooseUnit) return Unit
    return 42
}

// FILE: holder.kt
class ReturnBoundaryHolder {
    companion object {
        val first = run {
            if (chooseFirst()) return@run recordInitialization("O")
            recordInitialization("unexpected")
        }
        val second = recordInitialization("K")

        init {
            recordUnit("X")
        }
    }
}

class UnitPropertyHolder {
    companion object {
        val first = recordInitialization("P")
        val u: Unit = recordUnit("Y")
    }
}

object InitObject {
    val first = recordInitialization("Q")

    init {
        recordUnit("Z")
    }
}

// FILE: main.kt
fun box(): String {
    ReturnBoundaryHolder()
    if (initializationTrace != "OKX") return "companion final init: $initializationTrace"
    if (ReturnBoundaryHolder.first != "O") return "inline initializer return lost its value"
    if (ReturnBoundaryHolder.second != "K") return "initializer returned before second field"

    ReturnBoundaryHolder()
    if (initializationTrace != "OKX") return "companion initialization repeated: $initializationTrace"

    UnitPropertyHolder()
    if (initializationTrace != "OKXPY") return "companion final Unit property: $initializationTrace"
    if (UnitPropertyHolder.first != "P") return "initializer before Unit property lost its value"
    val storedUnit: Any = UnitPropertyHolder.u
    if (jsTypeOf(storedUnit) != "object") return "Unit property did not contain an object"
    if (storedUnit !== Unit) return "Unit property lost Unit value"
    UnitPropertyHolder()
    if (initializationTrace != "OKXPY") return "Unit property initialization repeated: $initializationTrace"

    val objectValue: Any = InitObject
    if (initializationTrace != "OKXPYQZ") return "object final init: $initializationTrace"
    if (jsTypeOf(objectValue) != "object") return "object not initialized"
    if (InitObject.first != "Q") return "object initializer lost its value"
    if (objectValue !== InitObject) return "object identity changed"
    if (initializationTrace != "OKXPYQZ") return "object initialization repeated: $initializationTrace"

    val ordinaryUnit = userUnitValue(true)
    if (jsTypeOf(ordinaryUnit) != "object") return "ordinary function did not return an object"
    if (ordinaryUnit !== Unit) return "ordinary function lost Unit value"
    if (userUnitValue(false) != 42) return "ordinary function lost non-Unit value"
    return "OK"
}
