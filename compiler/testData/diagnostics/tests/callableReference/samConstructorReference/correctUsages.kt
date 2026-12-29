// RUN_PIPELINE_TILL: CODEGEN
// ISSUE: KT-92622
// WITH_STDLIB

fun interface F { fun run() }

fun bar(f: (() -> Unit) -> F) {}
fun t20() = bar(::F)
val p2: (() -> Unit) -> F = ::F
fun anyArg(a: Any) {}
fun t21() = anyArg(::F)
fun kf(f: kotlin.reflect.KFunction1<() -> Unit, F>) {}
fun t22() = kf(::F)
fun sf(f: suspend (() -> Unit) -> F) {}
fun t23() = sf(::F)
fun t24() { ::F }
fun t25() = F(function = {})

/* GENERATED_FIR_TAGS: callableReference, functionDeclaration, functionalType, interfaceDeclaration, lambdaLiteral,
propertyDeclaration, suspend */
