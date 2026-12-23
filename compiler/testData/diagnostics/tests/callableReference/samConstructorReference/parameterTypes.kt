// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92622
// WITH_STDLIB
// The frontend reports nothing, and the JVM backend crashes: "Unexpected IR element found during code generation".

fun interface F { fun run() }
fun foo(f: Int) {}

fun foo1(f: (Int) -> F) {}
fun b1() = <!OTHER_ERROR_WITH_REASON!>foo1<!>(::<!OTHER_ERROR_WITH_REASON!>F<!>)

fun foo2(f: (() -> Unit) -> String) {}
fun b2() = <!OTHER_ERROR_WITH_REASON!>foo2<!>(::<!OTHER_ERROR_WITH_REASON!>F<!>)

fun foo3(f: F) {}
fun b3() = <!OTHER_ERROR_WITH_REASON!>foo3<!>(::<!OTHER_ERROR_WITH_REASON!>F<!>)

fun foo4(f: () -> Unit) {}
fun b4() = <!OTHER_ERROR_WITH_REASON!>foo4<!>(::<!OTHER_ERROR_WITH_REASON!>F<!>)

fun foo5(vararg f: Int) {}
fun b5() = <!OTHER_ERROR_WITH_REASON!>foo5<!>(1, ::<!OTHER_ERROR_WITH_REASON!>F<!>)

fun foo6(f: Int, g: Int) {}
fun b6() = <!OTHER_ERROR_WITH_REASON!>foo6<!>(::<!OTHER_ERROR_WITH_REASON!>F<!>, ::<!OTHER_ERROR_WITH_REASON!>F<!>)

fun b7() = <!OTHER_ERROR_WITH_REASON!>foo<!>(f = ::<!OTHER_ERROR_WITH_REASON!>F<!>)

/* GENERATED_FIR_TAGS: functionDeclaration, functionalType, integerLiteral, interfaceDeclaration, nullableType,
samConversion, vararg */
