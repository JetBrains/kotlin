// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-93004
// WITH_STDLIB
// LANGUAGE: +ContextParameters
// FILE: a.kt
class A

val otherFile = arrayListOf<(A<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><Int><!>) -> Unit>()

// FILE: b.kt
class Outer<T> {
    class Nested
}

fun useOtherFile() {
    otherFile.add <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>{}<!>
}

class Members<T> {
    val wrongNumber = arrayListOf<(A<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><Int><!>) -> Unit>()
    val missing = arrayListOf<(<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>List<!>) -> Unit>()
    val receiver = arrayListOf<A<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><Int><!>.() -> Unit>()
    val context = arrayListOf<context(A<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><Int><!>) () -> Unit>()
    val outer = arrayListOf<(Outer<!TYPE_ARGUMENTS_FOR_OUTER_CLASS_WHEN_NESTED_REFERENCED!><Int><!>.Nested) -> Unit>()
    val typeParameter = arrayListOf<(T<!TYPE_ARGUMENTS_NOT_ALLOWED!><Int><!>) -> Unit>()
    val defaultValue = arrayListOf<(x: Int = <!UNSUPPORTED!>1<!>) -> Unit>()
    val unresolved = arrayListOf<(<!UNRESOLVED_REFERENCE!>Unknown<!>) -> Unit>()

    fun use() {
        wrongNumber.add <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>{}<!>
        wrongNumber.add { <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>p<!> -> }
        wrongNumber.add(fun(<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>p<!>) {})
        wrongNumber.add { p: Any -> }
        missing.add <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>{}<!>
        receiver.add <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>{}<!>
        context.add <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>{}<!>
        outer.add <!TYPE_ARGUMENTS_FOR_OUTER_CLASS_WHEN_NESTED_REFERENCED!>{}<!>
        typeParameter.add <!TYPE_ARGUMENTS_NOT_ALLOWED!>{}<!>
        defaultValue.add {}
        unresolved.add <!UNRESOLVED_REFERENCE!>{}<!>
    }
}

fun explicitLambdaParameter() {
    val x = { p: A<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><Int><!> -> }
    x(A())
}

fun returned(): List<A<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><Int><!>> = TODO()

fun useReturned() {
    returned().<!CANNOT_INFER_PARAMETER_TYPE, UNRESOLVED_REFERENCE_WRONG_RECEIVER!>forEach<!> <!CANNOT_INFER_PARAMETER_TYPE!>{}<!>
}

fun interface Sam {
    fun on(a: A<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><Int><!>)
}

val sam = Sam <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>{}<!>

/* GENERATED_FIR_TAGS: anonymousFunction, classDeclaration, functionDeclaration, functionalType, interfaceDeclaration,
lambdaLiteral, localProperty, nestedClass, nullableType, propertyDeclaration, typeParameter, typeWithContext,
typeWithExtension */
