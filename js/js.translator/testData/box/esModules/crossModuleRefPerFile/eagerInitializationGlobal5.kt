// TARGET_BACKEND: JS_IR, JS_IR_ES6
// ES_MODULES
// KJS_WITH_FULL_RUNTIME
// PROPERTY_LAZY_INITIALIZATION

// MODULE: state
// FILE: state.kt
var eagerDefaultCalls = 0

// MODULE: lib(state)
// FILE: owner.kt
class EagerOwner(val value: String = createValue(), val defaultCompanion: Any = Companion) {
    companion object {
        fun createValue(): String = "OK"
    }
}

// FILE: eager.kt
@OptIn(kotlin.ExperimentalStdlibApi::class)
@EagerInitialization
val eagerOwner = createEagerOwner()

private fun createEagerOwner(): EagerOwner {
    eagerDefaultCalls++
    return EagerOwner()
}

// MODULE: main(state, lib)
// FILE: main.kt
fun box(): String {
    if (eagerDefaultCalls != 1) return "before property access: $eagerDefaultCalls"
    val owner = eagerOwner
    if (owner.value != "OK") return "trivial companion default argument: ${owner.value}"
    if (jsTypeOf(owner.defaultCompanion) != "object") return "eager default companion not initialized"
    if (owner.defaultCompanion !== EagerOwner.Companion) return "eager default companion identity"
    if (owner !== eagerOwner) return "eager property identity"
    if (eagerDefaultCalls != 1) return "after repeated property access: $eagerDefaultCalls"
    return "OK"
}
