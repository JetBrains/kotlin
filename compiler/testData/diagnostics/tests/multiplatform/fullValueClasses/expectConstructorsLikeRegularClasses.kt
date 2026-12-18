// RUN_PIPELINE_TILL: CODEGEN
// LANGUAGE: +FullValueClasses -AllowExpectValueClassesWithNoPrimaryConstructor
// LANGUAGE: -StrictEquals
// WITH_STDLIB
// MODULE: common

expect value class NoPrimaryConstructor

expect value class OnlySecondaryConstructors {
    constructor(value: Int)
    constructor(value: Int, other: String)
}

expect value class EmptyPrimaryConstructor()

expect value class PlainParameters(value: Int, other: String)

expect value class PrimaryAndSecondaryConstructors(value: Int) {
    constructor(value: String)
}

expect value class VarargParameter(vararg values: Int)

expect value class UnitAndNothingParameters(unit: Unit, nothing: Nothing?)

expect value class PropertiesInBody(value: Int, other: String) {
    val value: Int
    val other: String
}

expect value class PrivateConstructor private constructor(value: Int)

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
