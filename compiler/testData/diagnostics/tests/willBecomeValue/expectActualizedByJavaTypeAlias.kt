// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +MultiPlatformProjects, +AllowExpectValueClassesWithNoPrimaryConstructor
// WITH_STDLIB
// OPT_IN: kotlin.ExperimentalValueClassesApi
// MODULE: common
// FILE: common.kt

@WillBecomeValue
expect class WithoutOverrides

@WillBecomeValue
expect class WithOverrides

@WillBecomeValue
expect class WithPlainPrimaryConstructorParameters(<!WILL_BECOME_VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>value: Int<!>, <!WILL_BECOME_VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>other: String<!>)

@WillBecomeValue
expect class WithOnlySecondaryConstructors {
    <!EXPECT_WILL_BECOME_VALUE_CLASS_WITH_NO_PRIMARY_CONSTRUCTOR_HAS_SECONDARY!>constructor(value: Int)<!>
    <!EXPECT_WILL_BECOME_VALUE_CLASS_WITH_NO_PRIMARY_CONSTRUCTOR_HAS_SECONDARY!>constructor(value: Int, other: String)<!>
}

@WillBecomeValue
expect abstract class AbstractWithConstructor(value: Int)

// MODULE: platform()()(common)
// FILE: JWithoutOverrides.java

@kotlin.WillBecomeValue
public final class JWithoutOverrides {
    public JWithoutOverrides(int x) {}
}

// FILE: JWithOverrides.java

@kotlin.WillBecomeValue
public final class JWithOverrides {
    public JWithOverrides(int x) {}

    @Override public boolean equals(Object other) { return other instanceof JWithOverrides; }
    @Override public int hashCode() { return 0; }
    @Override public String toString() { return "JWithOverrides"; }
}

// FILE: JWithPlainPrimaryConstructorParameters.java

@kotlin.WillBecomeValue
public final class JWithPlainPrimaryConstructorParameters {
    public JWithPlainPrimaryConstructorParameters(int value, String other) {}
}

// FILE: JWithOnlySecondaryConstructors.java

@kotlin.WillBecomeValue
public final class JWithOnlySecondaryConstructors {
    public JWithOnlySecondaryConstructors(int value) {}
    public JWithOnlySecondaryConstructors(int value, String other) {}
}

// FILE: JAbstractWithConstructor.java

@kotlin.WillBecomeValue
public abstract class JAbstractWithConstructor {
    public JAbstractWithConstructor(int value) {}
}

// FILE: platform.kt

actual typealias WithoutOverrides = JWithoutOverrides

actual typealias WithOverrides = JWithOverrides

actual typealias WithPlainPrimaryConstructorParameters = JWithPlainPrimaryConstructorParameters

actual typealias WithOnlySecondaryConstructors = JWithOnlySecondaryConstructors

actual typealias AbstractWithConstructor = JAbstractWithConstructor

/* GENERATED_FIR_TAGS: actual, classDeclaration, expect, javaType, primaryConstructor, secondaryConstructor,
typeAliasDeclaration */
