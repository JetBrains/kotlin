// RUN_PIPELINE_TILL: CODEGEN
// IGNORE_FIR_DIAGNOSTICS
// LANGUAGE: +FullValueClasses -AllowExpectValueClassesWithNoPrimaryConstructor
// LANGUAGE: -StrictEquals
// WITH_STDLIB
// MODULE: common

expect <!ABSENCE_OF_PRIMARY_CONSTRUCTOR_FOR_VALUE_CLASS!>value<!> class NoPrimaryConstructor

expect <!ABSENCE_OF_PRIMARY_CONSTRUCTOR_FOR_VALUE_CLASS!>value<!> class OnlySecondaryConstructors {
    constructor(value: Int)
    constructor(value: Int, other: String)
}

expect value class EmptyPrimaryConstructor<!VALUE_CLASS_EMPTY_CONSTRUCTOR!>()<!>

expect value class PlainParameters(<!VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>value: Int<!>, <!VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>other: String<!>)

expect value class PrimaryAndSecondaryConstructors(<!VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>value: Int<!>) {
    constructor(value: String)
}

expect value class VarargParameter(<!VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>vararg values: Int<!>)

expect value class UnitAndNothingParameters(<!VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>unit: Unit<!>, <!VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>nothing: Nothing?<!>)

expect value class PropertiesInBody(<!VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>value: Int<!>, <!VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>other: String<!>) {
    val value: Int
    val other: String
}

expect value class PrivateConstructor private constructor(<!VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>value: Int<!>)

expect abstract value class AbstractOnlySecondaryConstructor {
    constructor(value: Int)
}

expect sealed value class SealedNoPrimaryConstructor

// MODULE: platform()()(common)

actual value class NoPrimaryConstructor(val value: Int)

actual value class OnlySecondaryConstructors actual constructor(val value: Int, val other: String) {
    actual constructor(value: Int) : this(value, "")
}

actual value class EmptyPrimaryConstructor(val value: Int) {
    actual constructor() : this(0)
}

actual value class PlainParameters actual constructor(val value: Int, val other: String)

actual value class PrimaryAndSecondaryConstructors actual constructor(val value: Int) {
    actual constructor(value: String) : this(value.length)
}

actual value class VarargParameter(val values: List<Int>) {
    actual constructor(vararg values: Int) : this(values.toList())
}

actual value class UnitAndNothingParameters actual constructor(val unit: Unit, val nothing: Nothing?)

actual value class PropertiesInBody actual constructor(actual val value: Int, actual val other: String)

actual value class PrivateConstructor private actual constructor(val value: Int)

actual abstract value class AbstractOnlySecondaryConstructor {
    actual constructor(value: Int)
}

actual sealed value class SealedNoPrimaryConstructor

fun test() {
    OnlySecondaryConstructors(1)
    OnlySecondaryConstructors(1, "")
    EmptyPrimaryConstructor()
    PlainParameters(1, "")
    PrimaryAndSecondaryConstructors("")
    VarargParameter(1, 2, 3)
    PropertiesInBody(1, "").value
}

/* GENERATED_FIR_TAGS: actual, classDeclaration, expect, functionDeclaration, integerLiteral, nullableType,
primaryConstructor, propertyDeclaration, sealed, secondaryConstructor, stringLiteral, vararg */
