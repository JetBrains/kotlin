// RUN_PIPELINE_TILL: FIR2IR
// ISSUE: KT-92622
// WITH_STDLIB
// The frontend reports nothing, and the JVM backend crashes: "Unexpected IR element found during code generation".

fun interface F { fun run() }
fun foo(f: Int) {}

class K(val i: Int)
fun c1() = K(::F)

open class Base(i: Int)
class D : Base(::F)

class X { fun mem(f: Int) {}; fun c2() = mem(::F) }

inline fun inl(f: Int) {}
fun c3() = inl(::F)

fun c4() = run { foo(::F) }
val c5 = { foo(::F) }

fun c6() = listOf(1).forEach(::F)

infix fun Int.op(i: Int) {}
fun c7() = 1 op ::F

fun c8(a: IntArray) { a[0] = ::F }
fun c9(m: MutableMap<String, Int>) { m["k"] = ::F }

fun c10() { return; foo(::F) }
fun c11() { throw Exception(); foo(::F) }

/* GENERATED_FIR_TAGS: assignment, classDeclaration, flexibleType, funWithExtensionReceiver, functionDeclaration,
inProjection, integerLiteral, interfaceDeclaration, lambdaLiteral, nullableType, primaryConstructor, propertyDeclaration,
samConversion, stringLiteral */
