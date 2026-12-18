// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +MultiPlatformProjects -AllowExpectValueClassesWithNoPrimaryConstructor
// WITH_STDLIB
// OPT_IN: kotlin.ExperimentalValueClassesApi
// MODULE: common

@WillBecomeValue
expect class <!ABSENCE_OF_PRIMARY_CONSTRUCTOR_FOR_WILL_BECOME_VALUE_CLASS!>NoPrimaryConstructor<!>

@WillBecomeValue
expect class <!ABSENCE_OF_PRIMARY_CONSTRUCTOR_FOR_WILL_BECOME_VALUE_CLASS!>OnlySecondaryConstructors<!> {
    constructor(value: Int)
    constructor(value: Int, other: String)
}

@WillBecomeValue
expect class EmptyPrimaryConstructor<!WILL_BECOME_VALUE_CLASS_EMPTY_CONSTRUCTOR!>()<!>

@WillBecomeValue
expect class PlainParameters(<!WILL_BECOME_VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>value: Int<!>, <!WILL_BECOME_VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>other: String<!>) {
    val value: Int
    val other: String
}

@WillBecomeValue
expect class VarargParameter(<!WILL_BECOME_VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>vararg values: Int<!>)

@WillBecomeValue
expect abstract class AbstractOnlySecondaryConstructor {
    constructor(value: Int)
}

@WillBecomeValue
expect sealed class SealedNoPrimaryConstructor

// MODULE: platform()()(common)

@WillBecomeValue
actual class NoPrimaryConstructor(val value: Int) {
    override fun equals(other: Any?): Boolean = TODO()
    override fun hashCode(): Int = TODO()
    override fun toString(): String = TODO()
}

@WillBecomeValue
actual class OnlySecondaryConstructors actual constructor(val value: Int, val other: String) {
    actual constructor(value: Int) : this(value, "")

    override fun equals(other: Any?): Boolean = TODO()
    override fun hashCode(): Int = TODO()
    override fun toString(): String = TODO()
}

@WillBecomeValue
actual class EmptyPrimaryConstructor(val value: Int) {
    actual constructor() : this(0)

    override fun equals(other: Any?): Boolean = TODO()
    override fun hashCode(): Int = TODO()
    override fun toString(): String = TODO()
}

@WillBecomeValue
actual class PlainParameters actual constructor(actual val value: Int, actual val other: String) {
    override fun equals(other: Any?): Boolean = TODO()
    override fun hashCode(): Int = TODO()
    override fun toString(): String = TODO()
}

@WillBecomeValue
actual class VarargParameter(val values: List<Int>) {
    actual constructor(vararg values: Int) : this(values.toList())

    override fun equals(other: Any?): Boolean = TODO()
    override fun hashCode(): Int = TODO()
    override fun toString(): String = TODO()
}

@WillBecomeValue
actual abstract class AbstractOnlySecondaryConstructor {
    actual constructor(value: Int)
}

@WillBecomeValue
actual sealed class SealedNoPrimaryConstructor

/* GENERATED_FIR_TAGS: actual, classDeclaration, expect, functionDeclaration, integerLiteral, nullableType,
primaryConstructor, propertyDeclaration, sealed, secondaryConstructor, stringLiteral, vararg */
