// RUN_PIPELINE_TILL: CODEGEN
// IGNORE_FIR_DIAGNOSTICS
// LANGUAGE: -FullValueClasses -AllowExpectValueClassesWithNoPrimaryConstructor -ExplicitInlineValueClassesSyntaxRequiredOnAllPlatforms
// LANGUAGE: -StrictEquals
// WITH_STDLIB
// MODULE: common

expect <!ABSENCE_OF_PRIMARY_CONSTRUCTOR_FOR_VALUE_CLASS!>value<!> class NoPrimaryConstructor

expect <!ABSENCE_OF_PRIMARY_CONSTRUCTOR_FOR_VALUE_CLASS!>value<!> class OnlySecondaryConstructor {
    constructor(value: Int)
}

expect value class EmptyPrimaryConstructor<!INLINE_CLASS_CONSTRUCTOR_WRONG_PARAMETERS_SIZE!>()<!>

expect <!INLINE_VALUE_CLASS_WITHOUT_EXPLICIT_INLINE_WARNING!>value<!> class PlainParameter(<!VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>value: Int<!>)

expect <!INLINE_VALUE_CLASS_WITHOUT_EXPLICIT_INLINE_WARNING!>value<!> class ValParameter(val value: Int)

// MODULE: platform()()(common)

@JvmInline
actual value class NoPrimaryConstructor(val value: Int)

@JvmInline
actual value class OnlySecondaryConstructor(val value: Int)

@JvmInline
actual value class EmptyPrimaryConstructor(val value: Int) {
    actual constructor() : this(0)
}

@JvmInline
actual value class PlainParameter(val value: Int)

@JvmInline
actual value class ValParameter(val value: Int)

/* GENERATED_FIR_TAGS: actual, classDeclaration, expect, integerLiteral, primaryConstructor, propertyDeclaration,
secondaryConstructor */
