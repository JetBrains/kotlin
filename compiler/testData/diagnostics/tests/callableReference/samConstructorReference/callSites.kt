// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92622
// WITH_STDLIB
// The frontend reports nothing, and the JVM backend crashes: "Unexpected IR element found during code generation".

fun interface F { fun run() }
fun foo(f: Int) {}

class K(val i: Int)
fun c1() = <!OTHER_ERROR_WITH_REASON!>K<!>(::<!OTHER_ERROR_WITH_REASON!>F<!>)

open class Base(i: Int)
class D : <!OTHER_ERROR_WITH_REASON!>Base<!>(::<!OTHER_ERROR_WITH_REASON!>F<!>)

class X { fun mem(f: Int) {}; fun c2() = <!OTHER_ERROR_WITH_REASON!>mem<!>(::<!OTHER_ERROR_WITH_REASON!>F<!>) }

<!NOTHING_TO_INLINE!>inline<!> fun inl(f: Int) {}
fun c3() = <!OTHER_ERROR_WITH_REASON!>inl<!>(::<!OTHER_ERROR_WITH_REASON!>F<!>)

fun c4() = run { <!OTHER_ERROR_WITH_REASON!>foo<!>(::<!OTHER_ERROR_WITH_REASON!>F<!>) }
val c5 = { <!OTHER_ERROR_WITH_REASON!>foo<!>(::<!OTHER_ERROR_WITH_REASON!>F<!>) }

fun c6() = listOf(1).<!OTHER_ERROR_WITH_REASON!>forEach<!>(::<!OTHER_ERROR_WITH_REASON!>F<!>)

infix fun Int.op(i: Int) {}
fun c7() = 1 <!OTHER_ERROR_WITH_REASON!>op<!> ::<!OTHER_ERROR_WITH_REASON!>F<!>

fun c8(a: IntArray) { <!OTHER_ERROR_WITH_REASON!>a[0]<!> = ::<!OTHER_ERROR_WITH_REASON!>F<!> }
fun c9(m: MutableMap<String, Int>) { <!OTHER_ERROR_WITH_REASON!>m["k"]<!> = ::<!OTHER_ERROR_WITH_REASON!>F<!> }

fun c10() { return; <!OTHER_ERROR_WITH_REASON!>foo<!>(::<!OTHER_ERROR_WITH_REASON!>F<!>) }
fun c11() { throw Exception(); <!OTHER_ERROR_WITH_REASON!>foo<!>(::<!OTHER_ERROR_WITH_REASON!>F<!>) }

/* GENERATED_FIR_TAGS: assignment, classDeclaration, flexibleType, funWithExtensionReceiver, functionDeclaration,
inProjection, integerLiteral, interfaceDeclaration, lambdaLiteral, nullableType, primaryConstructor, propertyDeclaration,
samConversion, stringLiteral */
