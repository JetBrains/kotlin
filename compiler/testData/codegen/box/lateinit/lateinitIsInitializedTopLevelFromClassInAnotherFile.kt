// IGNORE_KLIB_RUNTIME_ERRORS_WITH_CUSTOM_SECOND_STAGE: JS,Wasm-JS:2.4,2.5
// ^^^ Not a forward compatibility breach, but an effect of the regression test added for KT-89375:
//     K/JS and K/Wasm backends before 2.5.20 do not run the file initializers on `::prop.isInitialized` of a top-level lateinit property,
//     when it is checked from a class or an object, or from another file, e.g. via an inline function.
//     The test fails the same way when both stages are 2.5.0.

// KT-89375
// Like lateinitIsInitializedTopLevelFromClass.kt, but the check is triggered from another file.

// FILE: lib.kt
private lateinit var late: String
private val init = initLate()

private fun initLate() {
    late = "late"
}

class TopLevelLateinitObserver {
    fun check() = ::late.isInitialized
}

// FILE: main.kt
fun box(): String {
    if (!TopLevelLateinitObserver().check()) return "FAIL"
    return "OK"
}
