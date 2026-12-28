// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-93137
// WITH_STDLIB
// WITH_REFLECT

import kotlin.reflect.*

class Foo

fun f(x: Any) = x == Foo<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class.java
fun f1(x: Any) = Foo<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class.java == x
fun f3(x: Any) = x === Foo<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class.java
fun f4(x: Any) = when (x) {
    Foo<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class.java -> 1
    else -> 2
}
val p6 = <!SENSELESS_COMPARISON!>Foo<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class.java == null<!>

val p8 = <!USELESS_IS_CHECK!>Foo<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class.java is Class<*><!>
val p9 = Foo<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class.java as Any
val p10 = Foo<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class.java <!CAST_NEVER_SUCCEEDS!>as?<!> String

fun x1(x: Any) = Foo<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class.safeCast(x) == null
fun x2(x: Any) = Foo<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class.cast(x) == x
val x3 = Foo<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class.objectInstance == null

fun <T : Any> make(k: KClass<T>): T? = null
fun f71(x: Any) = x == make(Foo<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class)

class Box<T : Any>(val k: KClass<T>)
fun f70(x: Any) = x == Box(Foo<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class)

fun f20(x: Any) = x == Foo<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><*><!>::class.java
fun f21(x: Any) = x == Foo<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String, Int><!>::class.java
fun x59(x: Any) = x == Foo<<!SYNTAX!><!>>::class.java

object Ob
fun f33(x: Any) = x == Ob<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class.java

@JvmInline value class Va(val a: Int)
fun f35(x: Any) = x == Va<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class.java

fun f37(x: Any) = x == String<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><Int><!>::class.java
fun f39(x: Any) = x == java.util.Locale<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class.java
fun x31(x: Any): Boolean {
    class L31
    return x == L31<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class.java
}

class Outer3<T> {
    class N3
}
fun f96(x: Any) = x == <!CLASS_LITERAL_LHS_NOT_A_CLASS!><!TYPE_ARGUMENTS_FOR_OUTER_CLASS_WHEN_NESTED_REFERENCED!>Outer3<String>.N3<!>::class<!>.java

class Outer21<T> {
    companion object
}
fun x21(x: Any) = x == <!CLASS_LITERAL_LHS_NOT_A_CLASS!><!TYPE_ARGUMENTS_FOR_OUTER_CLASS_WHEN_NESTED_REFERENCED!>Outer21<String>.Companion<!>::class<!>.java

class Outer23 {
    class N23
}
fun x23(x: Any) = x == <!CLASS_LITERAL_LHS_NOT_A_CLASS!><!TYPE_ARGUMENTS_FOR_OUTER_CLASS_WHEN_NESTED_REFERENCED!>Outer23<String>.N23<!>::class<!>.java

class OutY1<out T>
val y1 = OutY1<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String, Int><!>::class.objectInstance == null
val y2 = Pair<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String, Int, Long><!>::class.objectInstance == null

class Out<out T>
fun f51(x: Any) = x == Out<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String, Int><!>::class.<!UNRESOLVED_REFERENCE_WRONG_RECEIVER!>java<!>
fun f53(x: Any) = x == Pair<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String, Int, Long><!>::class.<!UNRESOLVED_REFERENCE_WRONG_RECEIVER!>java<!>

val p16 = Foo<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class.java
fun f17(x: Any) = x == Foo<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class
fun f11(x: Any) = x.equals(Foo<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class.java)
fun f12(x: Any): Boolean {
    val c = Foo<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class.java
    return x == c
}

fun x17(x: Any) = x == run {
    Foo<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class.java
}
fun f82(x: Any) = x == Foo<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>()

open class Op
fun f30(x: Any) = x == Op<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class.java
enum class En { A }
fun f32(x: Any) = x == En<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class.java

class InvY3<T>
val y3 = InvY3<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String, Int><!>::class.objectInstance == null
class Two<A, B>
fun f54(x: Any) = x == Two<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>::class.<!UNRESOLVED_REFERENCE_WRONG_RECEIVER!>java<!>

// KT-76806
class WithInner<T> {
    <!WRONG_MODIFIER_TARGET!>inner<!> object Obj
    fun z1() = Obj == Obj
}
fun z2() {
    abstract class P<E> {
        <!LOCAL_OBJECT_NOT_ALLOWED!>object Skip<!>
        fun c() = Skip == Skip
    }
}

typealias Al = Foo
fun f60(x: Any) = x == Al<!WRONG_NUMBER_OF_TYPE_ARGUMENTS_IN_GET_CLASS_WARNING!><String><!>::class.java
inline fun <reified T : Any> f62(x: Any) = x == T<!TYPE_ARGUMENTS_NOT_ALLOWED_WARNING!><String><!>::class.java
fun f90(x: Any) = x == Foo::class.java
fun <T> f91(x: Any): Boolean {
    class L
    return x == L::class.java
}
class Outer<T> {
    inner class I
    fun f92(x: Any) = x == I::class.java
}
fun f99(x: Any) = x == Array<String>::class.java

/* GENERATED_FIR_TAGS: asExpression, classDeclaration, classReference, enumDeclaration, enumEntry, equalityExpression,
functionDeclaration, integerLiteral, isExpression, lambdaLiteral, localClass, localProperty, nestedClass, nullableType,
objectDeclaration, out, outProjection, primaryConstructor, propertyDeclaration, reified, starProjection,
typeAliasDeclaration, typeConstraint, typeParameter, whenExpression, whenWithSubject */
