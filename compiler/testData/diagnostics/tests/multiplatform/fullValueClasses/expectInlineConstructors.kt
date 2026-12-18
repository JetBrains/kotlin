// RUN_PIPELINE_TILL: CODEGEN
// IGNORE_FIR_DIAGNOSTICS
// LANGUAGE: +FullValueClasses +AllowExpectValueClassesWithNoPrimaryConstructor
// LANGUAGE: -StrictEquals
// WITH_STDLIB
// MODULE: common

@JvmInline
expect value class JvmInlineNoPrimaryConstructor

@JvmInline
expect value class JvmInlineOnlySecondaryConstructor {
    <!EXPECT_VALUE_CLASS_WITH_NO_PRIMARY_CONSTRUCTOR_HAS_SECONDARY!>constructor(value: Int)<!>
}

@JvmInline
expect value class JvmInlineEmptyPrimaryConstructor<!INLINE_CLASS_CONSTRUCTOR_WRONG_PARAMETERS_SIZE!>()<!>

@JvmInline
expect value class JvmInlinePlainParameter(<!VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>value: Int<!>)

expect inline value class InlineOnlySecondaryConstructor {
    <!EXPECT_VALUE_CLASS_WITH_NO_PRIMARY_CONSTRUCTOR_HAS_SECONDARY!>constructor(value: Int)<!>
}

expect inline value class InlinePlainParameter(<!VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>value: Int<!>)

// MODULE: platform()()(common)

@JvmInline
actual value class JvmInlineNoPrimaryConstructor(val value: Int)

@JvmInline
actual value class JvmInlineOnlySecondaryConstructor(val value: Int)

@JvmInline
actual value class JvmInlineEmptyPrimaryConstructor(val value: Int) {
    actual constructor() : this(0)
}

@JvmInline
actual value class JvmInlinePlainParameter(val value: Int)

actual inline value class InlineOnlySecondaryConstructor(val value: Int)

actual inline value class InlinePlainParameter(val value: Int)

/* GENERATED_FIR_TAGS: actual, classDeclaration, expect, integerLiteral, primaryConstructor, propertyDeclaration,
secondaryConstructor */
