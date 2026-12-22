// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92622
// WITH_STDLIB

fun interface F { fun run() }
fun foo(f: Int) {}

fun foo1(f: (Int) -> F) {}
fun b1() = foo1(::<!INAPPLICABLE_CANDIDATE!>F<!>)

fun foo2(f: (() -> Unit) -> String) {}
fun b2() = foo2(::<!INAPPLICABLE_CANDIDATE!>F<!>)

fun foo3(f: F) {}
fun b3() = foo3(::<!INAPPLICABLE_CANDIDATE!>F<!>)

fun foo4(f: () -> Unit) {}
fun b4() = foo4(::<!INAPPLICABLE_CANDIDATE!>F<!>)

fun foo5(vararg f: Int) {}
fun b5() = foo5(1, ::<!INAPPLICABLE_CANDIDATE!>F<!>)

fun foo6(f: Int, g: Int) {}
fun b6() = foo6(::<!INAPPLICABLE_CANDIDATE!>F<!>, ::<!INAPPLICABLE_CANDIDATE!>F<!>)

fun b7() = foo(f = ::<!INAPPLICABLE_CANDIDATE!>F<!>)

/* GENERATED_FIR_TAGS: functionDeclaration, functionalType, integerLiteral, interfaceDeclaration, nullableType,
samConversion, vararg */
