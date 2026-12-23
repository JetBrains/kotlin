// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-93004
// FILE: a.kt
class A

fun otherFile(f: A<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><Int><!>.() -> Unit) {}

// FILE: b.kt
class Outer<T> {
    class Nested
}

fun useOtherFile() {
    otherFile <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>{ <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>this<!> }<!>
}

fun explicitThis(f: A<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><Int><!>.() -> Unit) {}
fun labeledThis(f: A<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><Int><!>.() -> Unit) {}
fun implicitThis(f: A<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><Int><!>.() -> Unit) {}
fun missing(f: <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>List<!>.() -> Unit) {}
fun outer(f: Outer<!TYPE_ARGUMENTS_FOR_OUTER_CLASS_WHEN_NESTED_REFERENCED!><Int><!>.Nested.() -> Unit) {}
fun <T> typeParameter(t: T, f: T<!TYPE_ARGUMENTS_NOT_ALLOWED!><Int><!>.() -> Unit) {}
fun unresolved(f: <!UNRESOLVED_REFERENCE!>Unknown<!>.() -> Unit) {}

fun use() {
    explicitThis <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>{ <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>this<!> }<!>
    labeledThis <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>{ <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>this@labeledThis<!> }<!>
    implicitThis <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>{ <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>toString()<!> }<!>
    missing <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>{ <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>this<!> }<!>
    outer <!TYPE_ARGUMENTS_FOR_OUTER_CLASS_WHEN_NESTED_REFERENCED!>{ <!TYPE_ARGUMENTS_FOR_OUTER_CLASS_WHEN_NESTED_REFERENCED!>this<!> }<!>
    typeParameter(1) <!TYPE_ARGUMENTS_NOT_ALLOWED!>{ <!TYPE_ARGUMENTS_NOT_ALLOWED!>this<!> }<!>
    unresolved <!UNRESOLVED_REFERENCE!>{ <!UNRESOLVED_REFERENCE!>this<!> }<!>
}

fun A<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><Int><!>.extensionFunction() {
    <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>this<!>
    <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>toString()<!>
}

val A<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><Int><!>.extensionProperty get() = <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>this<!>

/* GENERATED_FIR_TAGS: classDeclaration, funWithExtensionReceiver, functionDeclaration, functionalType, getter,
integerLiteral, lambdaLiteral, nestedClass, nullableType, propertyDeclaration, propertyWithExtensionReceiver,
thisExpression, typeParameter, typeWithExtension */
