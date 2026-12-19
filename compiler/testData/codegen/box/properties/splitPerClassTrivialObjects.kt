// TARGET_BACKEND: JS_IR, JS_IR_ES6
// ES_MODULES
// SPLIT_PER_CLASS
// KJS_WITH_FULL_RUNTIME

object SingletonPerClass {
    fun value(): String = "OK"
}

class OwnerPerClass {
    companion object {
        fun value(): Int = 42
    }

    fun companion(): Any = Companion
}

class ReadFirstPerClass {
    companion object {
        fun value(): Int = 42
    }

    fun companion(): Any = Companion
}

class CallFirstPerClass {
    companion object {
        fun self(): Any = this
    }

    fun companion(): Any = Companion
}

fun box(): String {
    val readFirst: Any = ReadFirstPerClass.Companion
    if (jsTypeOf(readFirst) != "object") return "per-class read-first companion not initialized"
    if (ReadFirstPerClass.value() != 42) return "per-class read-first companion value"
    if (ReadFirstPerClass().companion() !== readFirst) return "per-class read-first companion changed after construction"

    val callFirst = CallFirstPerClass.self()
    if (jsTypeOf(callFirst) != "object") return "per-class call-first companion not initialized"
    if (callFirst !== CallFirstPerClass.Companion) return "per-class call-first companion identity"
    if (CallFirstPerClass().companion() !== callFirst) return "per-class call-first companion changed after construction"

    val owner = OwnerPerClass()
    if (jsTypeOf(owner.companion()) != "object") return "per-class companion not initialized"
    if (owner.companion() !== OwnerPerClass.Companion) return "per-class companion identity"
    if (OwnerPerClass.value() != 42) return "per-class companion value"
    if (jsTypeOf(SingletonPerClass) != "object") return "per-class object not initialized"
    if (SingletonPerClass.value() != "OK") return "per-class object value"
    if (OwnerPerClass().companion() !== owner.companion()) return "per-class repeated companion identity"
    return "OK"
}
