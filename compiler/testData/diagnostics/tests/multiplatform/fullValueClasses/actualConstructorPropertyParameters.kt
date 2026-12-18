// RUN_PIPELINE_TILL: CODEGEN
// IGNORE_FIR_DIAGNOSTICS
// LANGUAGE: +FullValueClasses -StrictEquals
// WITH_STDLIB
// OPT_IN: kotlin.ExperimentalValueClassesApi
// MODULE: common

expect value class FullWithoutActual(<!VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>value: Int<!>) {
    val value: Int
}

expect value class FullWithActual(<!VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>value: Int<!>) {
    val value: Int
}

expect value class FullMixed(<!VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>value: Int<!>, <!VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>other: String<!>) {
    val value: Int
    val other: String
}

expect value class FullWithUnmatchedActual(<!VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>value: Int<!>)

expect inline value class InlineWithoutActual(val value: Int)

expect inline value class InlineWithActual(val value: Int)

@JvmInline
expect value class JvmInlineWithoutActual(val value: Int)

@WillBecomeValue
expect class WillBecomeValueWithoutActual(<!WILL_BECOME_VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>value: Int<!>) {
    val value: Int
}

@WillBecomeValue
expect class WillBecomeValueWithActual(<!WILL_BECOME_VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>value: Int<!>) {
    val value: Int
}

// MODULE: platform()()(common)

actual value class FullWithoutActual actual constructor(val value: Int)

actual value class FullWithActual actual constructor(actual val value: Int)

actual value class FullMixed actual constructor(actual val value: Int, val other: String)

actual value class FullWithUnmatchedActual actual constructor(actual val <!ACTUAL_WITHOUT_EXPECT!>value<!>: Int)

actual inline value class InlineWithoutActual(val value: Int)

actual inline value class InlineWithActual(actual val value: Int)

@JvmInline
actual value class JvmInlineWithoutActual(val value: Int)

@WillBecomeValue
actual class WillBecomeValueWithoutActual actual constructor(val <!ACTUAL_MISSING!>value<!>: Int) {
    override fun equals(other: Any?): Boolean = TODO()
    override fun hashCode(): Int = TODO()
    override fun toString(): String = TODO()
}

@WillBecomeValue
actual class WillBecomeValueWithActual actual constructor(actual val value: Int) {
    override fun equals(other: Any?): Boolean = TODO()
    override fun hashCode(): Int = TODO()
    override fun toString(): String = TODO()
}

/* GENERATED_FIR_TAGS: actual, classDeclaration, expect, functionDeclaration, nullableType, primaryConstructor,
propertyDeclaration */
