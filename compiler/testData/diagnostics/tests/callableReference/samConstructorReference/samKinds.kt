// RUN_PIPELINE_TILL: FIR2IR
// ISSUE: KT-92622
// WITH_STDLIB
// The frontend reports nothing, and the JVM backend crashes: "Unexpected IR element found during code generation".

fun interface F { fun run() }
fun foo(f: Int) {}

fun a1() = foo(::F)
fun a2() = foo(::Runnable)
fun a3() = foo(::Comparator)

fun interface G<T> { fun r(t: T) }
fun a4() = foo(::G)

fun interface P { fun p(x: Int): String }
fun a5() = foo(::P)

class O { fun interface N { fun run() } }
fun a6() = foo(O::N)

typealias TA = F
fun a7() = foo(::TA)

@Deprecated("x", level = DeprecationLevel.HIDDEN)
fun interface H { fun run() }
fun a8() = foo(::H)

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, interfaceDeclaration, nestedClass, nullableType,
stringLiteral, typeAliasDeclaration, typeParameter */
