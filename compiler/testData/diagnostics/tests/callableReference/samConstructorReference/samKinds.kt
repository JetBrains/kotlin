// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92622
// WITH_STDLIB

fun interface F { fun run() }
fun foo(f: Int) {}

fun a1() = foo(::<!INAPPLICABLE_CANDIDATE!>F<!>)
fun a2() = foo(::<!INAPPLICABLE_CANDIDATE!>Runnable<!>)
fun a3() = foo(::<!INAPPLICABLE_CANDIDATE!>Comparator<!>)

fun interface G<T> { fun r(t: T) }
fun a4() = foo(::<!INAPPLICABLE_CANDIDATE!>G<!>)

fun interface P { fun p(x: Int): String }
fun a5() = foo(::<!INAPPLICABLE_CANDIDATE!>P<!>)

class O { fun interface N { fun run() } }
fun a6() = foo(O::<!INAPPLICABLE_CANDIDATE!>N<!>)

typealias TA = F
fun a7() = foo(::<!INAPPLICABLE_CANDIDATE!>TA<!>)

@Deprecated("x", level = DeprecationLevel.HIDDEN)
fun interface H { fun run() }
fun a8() = foo(::<!INAPPLICABLE_CANDIDATE!>H<!>)

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, interfaceDeclaration, nestedClass, nullableType,
stringLiteral, typeAliasDeclaration, typeParameter */
