// ISSUE: KT-52223
// IGNORE_BACKEND: JVM, NATIVE
// ^EagerInitialization is not supported on JVM, Native has different behaviour
// IGNORE_KLIB_RUNTIME_ERRORS_WITH_CUSTOM_SECOND_STAGE: JS:2.4,2.5 Wasm-JS:2.5
// ^^^ Not a forward compatibility breach, but an effect of the regression test added for KT-52223:
//     K/JS backends before 2.5.20 and K/Wasm backend 2.5.0 run the file initializers from an eagerly invoked top-level lambda.
//     The test fails the same way when both stages are 2.5.0.
// PROPERTY_LAZY_INITIALIZATION

// FILE: lib.kt
var initialized = false

// FILE: lib2.kt

@OptIn(kotlin.ExperimentalStdlibApi::class)
@EagerInitialization
val eagerLambda = { }

val lazyProperty = run { initialized = true }

// FILE: main.kt

fun box(): String {
    eagerLambda()
    if (initialized) return "fail: eagerLambda() initialized lazyProperty of its own file"
    lazyProperty
    if (!initialized) return "fail: lazyProperty was never initialized"
    return "OK"
}
