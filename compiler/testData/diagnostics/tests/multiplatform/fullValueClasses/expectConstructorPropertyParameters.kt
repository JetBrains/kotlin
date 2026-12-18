// RUN_PIPELINE_TILL: CODEGEN
// IGNORE_FIR_DIAGNOSTICS
// LANGUAGE: +FullValueClasses
// LANGUAGE: -StrictEquals
// LANGUAGE: -ExplicitInlineValueClassesSyntaxRequiredOnAllPlatforms
// WITH_STDLIB
// MODULE: common

expect value class ValParameter(<!EXPECTED_CLASS_CONSTRUCTOR_PROPERTY_PARAMETER!>val value: Int<!>)

expect value class MixedParameters(<!EXPECTED_CLASS_CONSTRUCTOR_PROPERTY_PARAMETER!>val value: Int<!>, other: String)

expect value class DefaultValueValParameter(<!EXPECTED_CLASS_CONSTRUCTOR_PROPERTY_PARAMETER!>val value: Int = 0<!>)

expect abstract value class AbstractValParameter(<!EXPECTED_CLASS_CONSTRUCTOR_PROPERTY_PARAMETER!>val value: Int<!>)

expect sealed value class SealedValParameter(<!EXPECTED_CLASS_CONSTRUCTOR_PROPERTY_PARAMETER!>val value: Int<!>)

@JvmInline
expect value class JvmInlineValParameter(val value: Int)

expect inline value class InlineValParameter(val value: Int)

expect <!INLINE_CLASS_DEPRECATED!>inline<!> class InlineClassValParameter(val value: Int)

// MODULE: platform()()(common)

actual value class ValParameter actual constructor(val <!ACTUAL_MISSING!>value<!>: Int)

actual value class MixedParameters actual constructor(val <!ACTUAL_MISSING!>value<!>: Int, val other: String)

actual value class DefaultValueValParameter actual constructor(val <!ACTUAL_MISSING!>value<!>: Int)

actual abstract value class AbstractValParameter actual constructor(value: Int) {
    actual val value: Int get() = 0
}

actual sealed value class SealedValParameter actual constructor(value: Int) {
    actual val value: Int get() = 0
}

@JvmInline
actual value class JvmInlineValParameter(val value: Int)

actual inline value class InlineValParameter(val value: Int)

actual <!INLINE_CLASS_DEPRECATED!>inline<!> class InlineClassValParameter(val value: Int)

/* GENERATED_FIR_TAGS: actual, classDeclaration, expect, getter, integerLiteral, primaryConstructor, propertyDeclaration,
sealed */
