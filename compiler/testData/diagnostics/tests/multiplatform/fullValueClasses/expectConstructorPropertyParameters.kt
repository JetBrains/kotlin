// RUN_PIPELINE_TILL: CODEGEN
// IGNORE_FIR_DIAGNOSTICS
// LANGUAGE: +FullValueClasses
// LANGUAGE: -StrictEquals
// LANGUAGE: -ExplicitInlineValueClassesSyntaxRequiredOnAllPlatforms
// WITH_STDLIB
// MODULE: common

expect value class ValParameter(val value: Int)

expect value class MixedParameters(val value: Int, <!VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>other: String<!>)

expect value class DefaultValueValParameter(val value: Int = 0)

expect abstract value class AbstractValParameter(<!ABSTRACT_VALUE_CLASS_CONSTRUCTOR_PROPERTY_PARAMETER!>val value: Int<!>)

expect sealed value class SealedValParameter(<!SEALED_VALUE_CLASS_CONSTRUCTOR_PROPERTY_PARAMETER!>val value: Int<!>)

@JvmInline
expect value class JvmInlineValParameter(val value: Int)

expect inline value class InlineValParameter(val value: Int)

expect <!INLINE_CLASS_DEPRECATED!>inline<!> class InlineClassValParameter(val value: Int)

// MODULE: platform()()(common)

actual value class ValParameter actual constructor(val value: Int)

actual value class MixedParameters actual constructor(val value: Int, val other: String)

actual value class DefaultValueValParameter actual constructor(val value: Int)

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
