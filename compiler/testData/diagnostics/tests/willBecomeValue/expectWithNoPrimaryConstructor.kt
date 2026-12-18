// RUN_PIPELINE_TILL: CODEGEN
// LANGUAGE: +MultiPlatformProjects, +AllowExpectValueClassesWithNoPrimaryConstructor
// WITH_STDLIB
// OPT_IN: kotlin.ExperimentalValueClassesApi
// MODULE: common

@WillBecomeValue
expect class CommonFinal {
    constructor(value: Int)

    override fun equals(other: Any?): Boolean
    override fun hashCode(): Int
    override fun toString(): String
}

// MODULE: platform()()(common)

@WillBecomeValue
actual class CommonFinal actual constructor(val value: Int) {
    actual override fun equals(other: Any?): Boolean = other is CommonFinal && other.value == value
    actual override fun hashCode(): Int = value
    actual override fun toString(): String = "CommonFinal($value)"
}

/* GENERATED_FIR_TAGS: actual, andExpression, classDeclaration, equalityExpression, expect, functionDeclaration,
isExpression, nullableType, operator, override, primaryConstructor, propertyDeclaration, secondaryConstructor, smartcast,
stringLiteral */
