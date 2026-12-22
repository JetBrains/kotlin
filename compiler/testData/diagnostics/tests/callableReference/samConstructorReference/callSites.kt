// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92622
// WITH_STDLIB

fun interface F { fun run() }
fun foo(f: Int) {}

class K(val i: Int)
fun c1() = K(::<!INAPPLICABLE_CANDIDATE!>F<!>)

open class Base(i: Int)
class D : Base(::<!INAPPLICABLE_CANDIDATE!>F<!>)

class X { fun mem(f: Int) {}; fun c2() = mem(::<!INAPPLICABLE_CANDIDATE!>F<!>) }

<!NOTHING_TO_INLINE!>inline<!> fun inl(f: Int) {}
fun c3() = inl(::<!INAPPLICABLE_CANDIDATE!>F<!>)

fun c4() = run { foo(::<!INAPPLICABLE_CANDIDATE!>F<!>) }
val c5 = { foo(::<!INAPPLICABLE_CANDIDATE!>F<!>) }

fun c6() = listOf(1).forEach(::<!INAPPLICABLE_CANDIDATE!>F<!>)

infix fun Int.op(i: Int) {}
fun c7() = 1 op ::<!INAPPLICABLE_CANDIDATE!>F<!>

fun c8(a: IntArray) { a[0] = ::<!INAPPLICABLE_CANDIDATE!>F<!> }
fun c9(m: MutableMap<String, Int>) { m["k"] = ::<!INAPPLICABLE_CANDIDATE!>F<!> }

fun c10() { return; foo(::<!INAPPLICABLE_CANDIDATE!>F<!>) }
fun c11() { throw Exception(); foo(::<!INAPPLICABLE_CANDIDATE!>F<!>) }

/* GENERATED_FIR_TAGS: assignment, classDeclaration, flexibleType, funWithExtensionReceiver, functionDeclaration,
inProjection, integerLiteral, interfaceDeclaration, lambdaLiteral, nullableType, primaryConstructor, propertyDeclaration,
samConversion, stringLiteral */
