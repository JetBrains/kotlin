// RUN_PIPELINE_TILL: FIR2IR
// ISSUE: KT-92622
// WITH_STDLIB
// The frontend reports nothing, and the JVM backend crashes: "Unexpected IR element found during code generation".

fun interface F { fun run() }
fun foo(f: Int) {}

fun foo1(f: (Int) -> F) {}
fun b1() = foo1(::F)

fun foo2(f: (() -> Unit) -> String) {}
fun b2() = foo2(::F)

fun foo3(f: F) {}
fun b3() = foo3(::F)

fun foo4(f: () -> Unit) {}
fun b4() = foo4(::F)

fun foo5(vararg f: Int) {}
fun b5() = foo5(1, ::F)

fun foo6(f: Int, g: Int) {}
fun b6() = foo6(::F, ::F)

fun b7() = foo(f = ::F)

/* GENERATED_FIR_TAGS: functionDeclaration, functionalType, integerLiteral, interfaceDeclaration, nullableType,
samConversion, vararg */
