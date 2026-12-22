// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92950

annotation class Ann(val i: Int)

open class Base(x: Any)

interface I

class Delegate {
    operator fun getValue(thisRef: Any?, property: Any?): Int = 0
}

fun delegate(x: Any): Delegate = Delegate()

fun usedInBody(x: Any = fun <T : CharSequence> <!ANONYMOUS_FUNCTION_WITH_NAME!>a<!>(p: T) = p.length) {}

fun recursive(x: Any = fun <T : CharSequence> <!ANONYMOUS_FUNCTION_WITH_NAME!>a<!>(): Int = a<String>()) {}

fun unresolvedBound(x: Any = fun <T : <!UNRESOLVED_REFERENCE!>Unresolved<!>> <!ANONYMOUS_FUNCTION_WITH_NAME!>a<!>() = 0) {}

fun cyclicBound(x: Any = fun <<!CYCLIC_GENERIC_UPPER_BOUND!>T : U<!>, <!CYCLIC_GENERIC_UPPER_BOUND!>U : T<!>> <!ANONYMOUS_FUNCTION_WITH_NAME!>a<!>() = 0) {}

fun whereBound(x: Any = fun <T> <!ANONYMOUS_FUNCTION_WITH_NAME!>a<!>() where T : Any = 0) {}

fun <R> outerTypeParameter(x: Any = fun <T : R> <!ANONYMOUS_FUNCTION_WITH_NAME!>a<!>() = 0) {}

fun nestedDefault(x: Any = fun <!ANONYMOUS_FUNCTION_WITH_NAME!>a<!>(y: Any = fun <T : Any> <!ANONYMOUS_FUNCTION_WITH_NAME!>b<!>() = 0) = 0) {}

fun annotated(x: Any = fun <<!WRONG_ANNOTATION_TARGET!>@Ann(<!UNRESOLVED_REFERENCE!>Unresolved<!>)<!> T : Any> <!ANONYMOUS_FUNCTION_WITH_NAME!>a<!>(@Ann(<!UNRESOLVED_REFERENCE!>p<!>) p: Int) = 0) {}

fun unnamed(x: Any = fun <!TYPE_PARAMETERS_NOT_ALLOWED!><T : Any><!> () = 0) {}

class PrimaryConstructor(x: Any = fun <T : Any> <!ANONYMOUS_FUNCTION_WITH_NAME!>a<!>() = 0)

class ConstructorDelegation(x: Any) {
    constructor() : this(fun <T : Any> <!ANONYMOUS_FUNCTION_WITH_NAME!>a<!>() = 0)
}

class SuperCall : Base(fun <T : Any> <!ANONYMOUS_FUNCTION_WITH_NAME!>a<!>() = 0)

class InterfaceDelegation : I by (fun <T : Any> <!ANONYMOUS_FUNCTION_WITH_NAME!>a<!>() = 0)

class Member {
    fun member(x: Any = fun <T : Any> <!ANONYMOUS_FUNCTION_WITH_NAME!>a<!>() = 0) {}

    val property by delegate(fun <T : Any> <!ANONYMOUS_FUNCTION_WITH_NAME!>a<!>() = 0)
}

enum class E(val x: Any) {
    A(fun <T : Any> <!ANONYMOUS_FUNCTION_WITH_NAME!>a<!>() = 0)
}

val topLevelProperty by delegate(fun <T : Any> <!ANONYMOUS_FUNCTION_WITH_NAME!>a<!>() = 0)

/* GENERATED_FIR_TAGS: annotationDeclaration, anonymousFunction, classDeclaration, enumDeclaration, enumEntry,
functionDeclaration, inheritanceDelegation, integerLiteral, interfaceDeclaration, localFunction, nullableType,
primaryConstructor, propertyDeclaration, propertyDelegate, secondaryConstructor, typeConstraint, typeParameter */
