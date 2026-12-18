// LL_FIR_DIVERGENCE
// The compiler reports ACTUAL_ANNOTATIONS_NOT_MATCH_EXPECT in the IR actualizer, which the frontend errors don't let it reach,
// while Analysis API reports it in the frontend
// LL_FIR_DIVERGENCE
// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +MultiPlatformProjects +FullValueClasses +AllowExpectValueClassesWithNoPrimaryConstructor
// LANGUAGE: -StrictEquals
// WITH_STDLIB
// OPT_IN: kotlin.ExperimentalValueClassesApi
// MODULE: common
// FILE: common.kt

@WillBecomeValue
expect class ExpectWillBecomeValueClassActualFullValueClass

expect value class ExpectFullValueClassActualWillBecomeValueClass

@WillBecomeValue
expect class ExpectWillBecomeValueClassActualInlineValueClass

expect inline value class ExpectInlineValueClassActualWillBecomeValueClass

@WillBecomeValue
expect object ExpectWillBecomeValueObjectActualValueObject

expect value object ExpectValueObjectActualWillBecomeValueObject

@WillBecomeValue
expect class ExpectWillBecomeValueClassActualTypeAliasToFullValueClass

expect value class ExpectFullValueClassActualTypeAliasToWillBecomeValueClass

@WillBecomeValue
expect class ExpectWillBecomeValueClassActualTypeAliasToInlineValueClass

expect inline value class ExpectInlineValueClassActualTypeAliasToWillBecomeValueClass

@WillBecomeValue
expect object ExpectWillBecomeValueObjectActualTypeAliasToValueObject

expect value object ExpectValueObjectActualTypeAliasToWillBecomeValueObject

expect value class ExpectFullValueClassActualTypeAliasToJavaWillBecomeValueClass

expect inline value class ExpectInlineValueClassActualTypeAliasToJavaWillBecomeValueClass

// MODULE: platform()()(common)
// FILE: JWillBecomeValue.java

@kotlin.WillBecomeValue
public final class JWillBecomeValue {
    public JWillBecomeValue(int x) {}

    @Override public boolean equals(Object other) { return other instanceof JWillBecomeValue; }
    @Override public int hashCode() { return 0; }
    @Override public String toString() { return "JWillBecomeValue"; }
}

// FILE: platform.kt

actual value class <!ACTUAL_ANNOTATIONS_NOT_MATCH_EXPECT, EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS!>ExpectWillBecomeValueClassActualFullValueClass<!>(val value: Int)

@WillBecomeValue
actual class <!EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS!>ExpectFullValueClassActualWillBecomeValueClass<!>(val value: Int) {
    override fun equals(other: Any?): Boolean = TODO()
    override fun hashCode(): Int = TODO()
    override fun toString(): String = TODO()
}

actual inline value class <!ACTUAL_ANNOTATIONS_NOT_MATCH_EXPECT, EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS!>ExpectWillBecomeValueClassActualInlineValueClass<!>(val value: Int)

@WillBecomeValue
actual class <!EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS!>ExpectInlineValueClassActualWillBecomeValueClass<!>(val value: Int) {
    override fun equals(other: Any?): Boolean = TODO()
    override fun hashCode(): Int = TODO()
    override fun toString(): String = TODO()
}

actual value object <!ACTUAL_ANNOTATIONS_NOT_MATCH_EXPECT, EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS!>ExpectWillBecomeValueObjectActualValueObject<!>

@WillBecomeValue
actual object <!EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS!>ExpectValueObjectActualWillBecomeValueObject<!> {
    override fun toString(): String = TODO()
}

value class FullValueClass(val value: Int)

inline value class InlineValueClass(val value: Int)

value object ValueObject

@WillBecomeValue
class WillBecomeValueClass(val value: Int) {
    override fun equals(other: Any?): Boolean = TODO()
    override fun hashCode(): Int = TODO()
    override fun toString(): String = TODO()
}

@WillBecomeValue
object WillBecomeValueObject {
    override fun toString(): String = TODO()
}

actual typealias <!ACTUAL_ANNOTATIONS_NOT_MATCH_EXPECT, EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS!>ExpectWillBecomeValueClassActualTypeAliasToFullValueClass<!> = FullValueClass

actual typealias <!EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS!>ExpectFullValueClassActualTypeAliasToWillBecomeValueClass<!> = WillBecomeValueClass

actual typealias <!ACTUAL_ANNOTATIONS_NOT_MATCH_EXPECT, EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS!>ExpectWillBecomeValueClassActualTypeAliasToInlineValueClass<!> = InlineValueClass

actual typealias <!EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS!>ExpectInlineValueClassActualTypeAliasToWillBecomeValueClass<!> = WillBecomeValueClass

actual typealias <!ACTUAL_ANNOTATIONS_NOT_MATCH_EXPECT, EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS!>ExpectWillBecomeValueObjectActualTypeAliasToValueObject<!> = ValueObject

actual typealias <!EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS!>ExpectValueObjectActualTypeAliasToWillBecomeValueObject<!> = WillBecomeValueObject

actual typealias <!EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS!>ExpectFullValueClassActualTypeAliasToJavaWillBecomeValueClass<!> = JWillBecomeValue

actual typealias <!EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS!>ExpectInlineValueClassActualTypeAliasToJavaWillBecomeValueClass<!> = JWillBecomeValue

/* GENERATED_FIR_TAGS: actual, classDeclaration, expect, functionDeclaration, javaType, nullableType, objectDeclaration,
primaryConstructor, propertyDeclaration, typeAliasDeclaration */
