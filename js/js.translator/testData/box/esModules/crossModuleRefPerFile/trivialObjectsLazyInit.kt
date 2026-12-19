// TARGET_BACKEND: JS_IR, JS_IR_ES6
// ES_MODULES
// SPLIT_PER_FILE
// KJS_WITH_FULL_RUNTIME

// MODULE: lib
// FILE: declarations.kt
object PlainSingleton {
    fun value(): String = "OK"
}

object ConstOnlySingleton {
    const val VALUE: Int = 42
    fun value(): Int = VALUE
}

class WithTrivialCompanion {
    companion object {
        fun value(): String = "OK"
    }

    fun companion(): Any = Companion
}

class ReadFirstOwner {
    companion object {
        fun value(): Int = 42
    }

    fun companion(): Any = Companion
}

class CallFirstOwner {
    companion object {
        fun self(): Any = this
    }

    fun companion(): Any = Companion
}

enum class WithTrivialEnumCompanion {
    FIRST, SECOND;

    companion object {
        fun self(): Any = this
    }
}

interface WithInterfaceCompanion {
    companion object {
        fun value(): Int = 42
    }
}

// MODULE: main(lib)
// FILE: main.kt
fun box(): String {
    val readFirst: Any = ReadFirstOwner.Companion
    if (jsTypeOf(readFirst) != "object") return "read-first companion not initialized"
    if (ReadFirstOwner.value() != 42) return "read-first companion value"
    if (ReadFirstOwner().companion() !== readFirst) return "read-first companion changed after construction"

    val callFirst = CallFirstOwner.self()
    if (jsTypeOf(callFirst) != "object") return "call-first companion not initialized"
    if (callFirst !== CallFirstOwner.Companion) return "call-first companion identity"
    if (CallFirstOwner().companion() !== callFirst) return "call-first companion changed after construction"

    val enumCompanion = WithTrivialEnumCompanion.self()
    if (jsTypeOf(enumCompanion) != "object") return "enum companion not initialized"
    if (enumCompanion !== WithTrivialEnumCompanion.Companion) return "enum companion identity"
    val entries = WithTrivialEnumCompanion.entries
    if (entries.size != 2) return "enum entry count: ${entries.size}"
    if (entries[0] !== WithTrivialEnumCompanion.FIRST) return "first enum entry identity"
    if (entries[1] !== WithTrivialEnumCompanion.SECOND) return "second enum entry identity"

    val owner = WithTrivialCompanion()
    if (jsTypeOf(owner.companion()) != "object") return "class companion not initialized"
    if (owner.companion() !== WithTrivialCompanion.Companion) return "class companion identity"
    if (WithTrivialCompanion.value() != "OK") return "class companion value"
    if (jsTypeOf(WithInterfaceCompanion.Companion) != "object") return "interface companion not initialized"
    if (WithInterfaceCompanion.value() != 42) return "interface companion value"
    if (jsTypeOf(PlainSingleton) != "object") return "plain object not initialized"
    if (PlainSingleton.value() != "OK") return "plain object value"
    if (WithTrivialCompanion().companion() !== owner.companion()) return "repeated class companion identity"
    if (jsTypeOf(ConstOnlySingleton) != "object") return "const-only object not initialized"
    if (ConstOnlySingleton.value() != 42) return "const-only object value"
    val unitValue: Any = Unit
    if (jsTypeOf(unitValue) != "object") return "Unit not initialized"
    if (unitValue !== Unit) return "Unit identity"
    return "OK"
}
