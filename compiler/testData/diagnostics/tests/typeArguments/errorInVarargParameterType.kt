// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-93004
class A

class Outer<T> {
    class Nested
}

fun wrongNumber(vararg p: A<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><Int><!>) {}
fun missing(vararg p: <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>List<!>) {}
fun <T> typeParameter(vararg p: T<!TYPE_ARGUMENTS_NOT_ALLOWED!><Int><!>) {}
fun outer(vararg p: Outer<!TYPE_ARGUMENTS_FOR_OUTER_CLASS_WHEN_NESTED_REFERENCED!><Int><!>.Nested) {}

class Constructor(vararg p: A<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><Int><!>)
class Property(vararg val p: A<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><Int><!>)

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, nestedClass, nullableType, outProjection,
primaryConstructor, propertyDeclaration, typeParameter, vararg */
