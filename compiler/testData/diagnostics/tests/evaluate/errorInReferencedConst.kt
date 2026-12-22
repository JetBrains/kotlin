// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-93003
// WITH_STDLIB
// LANGUAGE: +IntrinsicConstEvaluation
// FILE: a.kt
const val otherFile: Int = <!CONST_VAL_WITH_NON_CONST_INITIALIZER, DIVISION_BY_ZERO!>0.div(0)<!>

// FILE: b.kt
const val useOtherFile: Int = <!CONST_VAL_WITH_NON_CONST_INITIALIZER!>otherFile<!>
const val useTwice: Int = <!CONST_VAL_WITH_NON_CONST_INITIALIZER!>useOtherFile<!>

const val broken: Int = 1 + 2 * (<!CONST_VAL_WITH_NON_CONST_INITIALIZER, DIVISION_BY_ZERO!>3 / 0<!>)
const val use: Int = <!CONST_VAL_WITH_NON_CONST_INITIALIZER!>broken<!>
const val useInCall: Int = <!CONST_VAL_WITH_NON_CONST_INITIALIZER!>broken<!> + 1
const val useInString: String = "x$<!CONST_VAL_WITH_NON_CONST_INITIALIZER!>broken<!>"

object O {
    const val broken: Int = <!CONST_VAL_WITH_NON_CONST_INITIALIZER, DIVISION_BY_ZERO!>1 % 0<!>
}

const val useInObject: Int = <!CONST_VAL_WITH_NON_CONST_INITIALIZER!>O.broken<!>

const val blankPrefix: String = <!CONST_VAL_WITH_NON_CONST_INITIALIZER, TRIM_MARGIN_BLANK_PREFIX!>"a".trimMargin(" ")<!>
const val useBlankPrefix: String = <!CONST_VAL_WITH_NON_CONST_INITIALIZER!>blankPrefix<!>

const val recursive1: Int = <!CONST_VAL_WITH_NON_CONST_INITIALIZER, UNINITIALIZED_VARIABLE!>recursive2<!>
const val recursive2: Int = <!CONST_VAL_WITH_NON_CONST_INITIALIZER!>recursive1<!>
const val useRecursive: Int = <!CONST_VAL_WITH_NON_CONST_INITIALIZER!>recursive1<!>

annotation class Ann(val x: Int)
annotation class AnnString(val x: String)
annotation class AnnArray(val x: IntArray)

@Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>broken<!>)
fun annotated() {}

@Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>broken<!> + 1)
fun annotatedWithCall() {}

@Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>otherFile<!>)
fun annotatedWithOtherFile() {}

@AnnString(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>blankPrefix<!>)
fun annotatedWithBlankPrefix() {}

@AnnArray(<!NON_CONST_VAL_USED_IN_CONSTANT_EXPRESSION!>[1, <!ANNOTATION_ARGUMENT_MUST_BE_CONST!>broken<!>]<!>)
fun annotatedWithArray() {}

const val infinity: Double = 1.0 / 0
const val useInfinity: Double = infinity

/* GENERATED_FIR_TAGS: additiveExpression, annotationDeclaration, collectionLiteral, functionDeclaration, integerLiteral,
multiplicativeExpression, objectDeclaration, primaryConstructor, propertyDeclaration, stringLiteral */
