// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92622
// WITH_STDLIB
// The frontend reports nothing, and the JVM backend crashes: "Unexpected IR element found during code generation".

fun interface F { fun run() }
fun foo(f: Int) {}

fun a1() = <!OTHER_ERROR_WITH_REASON!>foo<!>(::<!OTHER_ERROR_WITH_REASON!>F<!>)
fun a2() = <!OTHER_ERROR_WITH_REASON!>foo<!>(::<!OTHER_ERROR_WITH_REASON!>Runnable<!>)
fun a3() = <!OTHER_ERROR_WITH_REASON!>foo<!>(::<!OTHER_ERROR_WITH_REASON!>Comparator<!>)

fun interface G<T> { fun r(t: T) }
fun a4() = <!OTHER_ERROR_WITH_REASON!>foo<!>(::<!OTHER_ERROR_WITH_REASON!>G<!>)

fun interface P { fun p(x: Int): String }
fun a5() = <!OTHER_ERROR_WITH_REASON!>foo<!>(::<!OTHER_ERROR_WITH_REASON!>P<!>)

class O { fun interface N { fun run() } }
fun a6() = <!OTHER_ERROR_WITH_REASON!>foo<!>(O::<!OTHER_ERROR_WITH_REASON!>N<!>)

typealias TA = F
fun a7() = <!OTHER_ERROR_WITH_REASON!>foo<!>(::<!OTHER_ERROR_WITH_REASON!>TA<!>)

@Deprecated("x", level = DeprecationLevel.HIDDEN)
fun interface H { fun run() }
fun a8() = <!OTHER_ERROR_WITH_REASON!>foo<!>(::<!OTHER_ERROR_WITH_REASON!>H<!>)

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, interfaceDeclaration, nestedClass, nullableType,
stringLiteral, typeAliasDeclaration, typeParameter */
