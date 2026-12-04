// IGNORE_KLIB_RUNTIME_ERRORS_WITH_CUSTOM_SECOND_STAGE: WASM:2.4,2.5
// ^^^ KT-91402 K/Wasm: KClass.qualifiedName exposes synthetic names for lambdas and callable references

// TARGET_BACKEND: WASM
// IGNORE_KLIB_RUNTIME_ERRORS_WITH_CUSTOM_SECOND_STAGE: Wasm-JS:2.4,2.5
// ^^^ Not a forward compatibility breach, but an effect of the regression test added for KT-91402:
//     K/Wasm backends before 2.5.20 return non-null names for classes of lambdas and callable references.
//     The test fails the same way when both stages are 2.5.0.

fun topFun(x: Int) = x + 1

val topVal = 42
var topVar = 1

fun box(): String {
    val lambda: (Int) -> Int = { it * 2 }
    if (lambda::class.qualifiedName != null) return "Fail1: ${lambda::class.qualifiedName}"
    if (lambda::class.simpleName != null) return "Fail2: ${lambda::class.simpleName}"

    val suspendLambda: suspend () -> Int = { 1 }
    if (suspendLambda::class.qualifiedName != null) return "Fail3: ${suspendLambda::class.qualifiedName}"
    if (suspendLambda::class.simpleName != null) return "Fail4: ${suspendLambda::class.simpleName}"

    val reference: (Int) -> Int = ::topFun
    if (reference::class.qualifiedName != null) return "Fail5: ${reference::class.qualifiedName}"
    if (reference::class.simpleName != null) return "Fail6: ${reference::class.simpleName}"

    val propertyReference = ::topVal
    if (propertyReference::class.qualifiedName != null) return "Fail7: ${propertyReference::class.qualifiedName}"
    if (propertyReference::class.simpleName != null) return "Fail8: ${propertyReference::class.simpleName}"

    val mutablePropertyReference = ::topVar
    if (mutablePropertyReference::class.qualifiedName != null) return "Fail9: ${mutablePropertyReference::class.qualifiedName}"
    if (mutablePropertyReference::class.simpleName != null) return "Fail10: ${mutablePropertyReference::class.simpleName}"

    // Sanity check: a named class keeps its simple name
    class Local
    if (Local::class.simpleName != "Local") return "Fail11"
    if (NonLocal::class.qualifiedName != "NonLocal") return "Fail12"

    return "OK"
}

class NonLocal
