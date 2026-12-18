// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +MultiPlatformProjects
// WITH_STDLIB
// OPT_IN: kotlin.ExperimentalValueClassesApi
// MODULE: common

@WillBecomeValue
expect class ValParameter(<!EXPECTED_CLASS_CONSTRUCTOR_PROPERTY_PARAMETER!>val value: Int<!>)

@WillBecomeValue
expect abstract class AbstractValParameter(<!ABSTRACT_WILL_BECOME_VALUE_CLASS_CONSTRUCTOR_PROPERTY_PARAMETER, EXPECTED_CLASS_CONSTRUCTOR_PROPERTY_PARAMETER!>val value: Int<!>)

@WillBecomeValue
expect sealed class SealedValParameter(<!EXPECTED_CLASS_CONSTRUCTOR_PROPERTY_PARAMETER, SEALED_WILL_BECOME_VALUE_CLASS_CONSTRUCTOR_PROPERTY_PARAMETER!>val value: Int<!>)

// MODULE: platform()()(common)

@WillBecomeValue
actual class ValParameter actual constructor(actual val value: Int) {
    override fun equals(other: Any?): Boolean = TODO()
    override fun hashCode(): Int = TODO()
    override fun toString(): String = TODO()
}

@WillBecomeValue
actual abstract class AbstractValParameter actual constructor(value: Int) {
    actual val value: Int get() = 0
}

@WillBecomeValue
actual sealed class SealedValParameter actual constructor(value: Int) {
    actual val value: Int get() = 0
}

/* GENERATED_FIR_TAGS: actual, classDeclaration, expect, functionDeclaration, getter, integerLiteral, nullableType,
primaryConstructor, propertyDeclaration, sealed */
