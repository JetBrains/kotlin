// IGNORE_KLIB_RUNTIME_ERRORS_WITH_CUSTOM_SECOND_STAGE: JS,Wasm-JS:2.4,2.5
// ^^^ Not a forward compatibility breach, but an effect of the regression test added for KT-91246:
//     K/JS and K/Wasm backends before 2.5.20 do not run the file initializers on `::prop.isInitialized` of a top-level lateinit property,
//     when it is checked from a class or an object, or from another file, e.g. via an inline function.
//     The test fails the same way when both stages are 2.5.0.

// ISSUE: KT-91246

// FILE: state.kt
var libFileInitTriggered = false

// FILE: lib.kt
private lateinit var late: String
private val init = initLate()

private fun initLate() {
    libFileInitTriggered = true
    late = "late"
}

class TopLevelLateinitGetterObserver {
    val check: Boolean
        get() {
            if (libFileInitTriggered) return false
            val result = ::late.isInitialized
            if (!libFileInitTriggered) return false
            return result
        }
}

// FILE: main.kt
fun box(): String {
    val observer = TopLevelLateinitGetterObserver()
    if (libFileInitTriggered) return "FAIL 1: file initializers must not run upon instance creation"
    if (!observer.check) return "FAIL 2"
    if (!libFileInitTriggered) return "FAIL 3: file initializers must run upon first ::late.isInitialized evaluation"
    return "OK"
}
