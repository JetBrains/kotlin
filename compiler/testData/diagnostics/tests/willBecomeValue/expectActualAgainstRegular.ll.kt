// LL_FIR_DIVERGENCE
// The compiler reports ACTUAL_ANNOTATIONS_NOT_MATCH_EXPECT in the IR actualizer, on the 'actual' modifier,
// while Analysis API reports it in the frontend, on the declaration name
// LL_FIR_DIVERGENCE
// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +MultiPlatformProjects
// WITH_STDLIB
// OPT_IN: kotlin.ExperimentalValueClassesApi
// MODULE: common
// FILE: common.kt

@WillBecomeValue
expect class <!ABSENCE_OF_PRIMARY_CONSTRUCTOR_FOR_WILL_BECOME_VALUE_CLASS!>ExpectWillBecomeValueClassActualRegularClass<!>

expect class ExpectRegularClassActualWillBecomeValueClass

@WillBecomeValue
expect object ExpectWillBecomeValueObjectActualRegularObject

expect object ExpectRegularObjectActualWillBecomeValueObject

@WillBecomeValue
expect class <!ABSENCE_OF_PRIMARY_CONSTRUCTOR_FOR_WILL_BECOME_VALUE_CLASS!>ExpectWillBecomeValueClassActualTypeAliasToRegularClass<!>

expect class ExpectRegularClassActualTypeAliasToWillBecomeValueClass

@WillBecomeValue
expect object ExpectWillBecomeValueObjectActualTypeAliasToRegularObject

expect object ExpectRegularObjectActualTypeAliasToWillBecomeValueObject

@WillBecomeValue
expect class <!ABSENCE_OF_PRIMARY_CONSTRUCTOR_FOR_WILL_BECOME_VALUE_CLASS!>ExpectWillBecomeValueClassActualTypeAliasToJavaClass<!>

expect class ExpectRegularClassActualTypeAliasToJavaWillBecomeValueClass

// MODULE: platform()()(common)
// FILE: JRegular.java

public final class JRegular {
    public JRegular(int x) {}
}

// FILE: JWillBecomeValue.java

@kotlin.WillBecomeValue
public final class JWillBecomeValue {
    public JWillBecomeValue(int x) {}

    @Override public boolean equals(Object other) { return other instanceof JWillBecomeValue; }
    @Override public int hashCode() { return 0; }
    @Override public String toString() { return "JWillBecomeValue"; }
}

// FILE: platform.kt

actual class <!ACTUAL_ANNOTATIONS_NOT_MATCH_EXPECT!>ExpectWillBecomeValueClassActualRegularClass<!>

@WillBecomeValue
actual class ExpectRegularClassActualWillBecomeValueClass(val value: Int) {
    override fun equals(other: Any?): Boolean = TODO()
    override fun hashCode(): Int = TODO()
    override fun toString(): String = TODO()
}

actual object <!ACTUAL_ANNOTATIONS_NOT_MATCH_EXPECT!>ExpectWillBecomeValueObjectActualRegularObject<!>

@WillBecomeValue
actual object ExpectRegularObjectActualWillBecomeValueObject {
    override fun toString(): String = TODO()
}

class RegularClass

@WillBecomeValue
class WillBecomeValueClass(val value: Int) {
    override fun equals(other: Any?): Boolean = TODO()
    override fun hashCode(): Int = TODO()
    override fun toString(): String = TODO()
}

object RegularObject

@WillBecomeValue
object WillBecomeValueObject {
    override fun toString(): String = TODO()
}

actual typealias <!ACTUAL_ANNOTATIONS_NOT_MATCH_EXPECT!>ExpectWillBecomeValueClassActualTypeAliasToRegularClass<!> = RegularClass

actual typealias ExpectRegularClassActualTypeAliasToWillBecomeValueClass = WillBecomeValueClass

actual typealias <!ACTUAL_ANNOTATIONS_NOT_MATCH_EXPECT!>ExpectWillBecomeValueObjectActualTypeAliasToRegularObject<!> = RegularObject

actual typealias ExpectRegularObjectActualTypeAliasToWillBecomeValueObject = WillBecomeValueObject

actual typealias <!ACTUAL_ANNOTATIONS_NOT_MATCH_EXPECT!>ExpectWillBecomeValueClassActualTypeAliasToJavaClass<!> = JRegular

actual typealias ExpectRegularClassActualTypeAliasToJavaWillBecomeValueClass = JWillBecomeValue

/* GENERATED_FIR_TAGS: actual, classDeclaration, expect, functionDeclaration, javaType, nullableType, objectDeclaration,
primaryConstructor, propertyDeclaration, typeAliasDeclaration */
