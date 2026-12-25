// LL_FIR_DIVERGENCE
// Not a real LL divergence, it is just tiered runners reporting errors from the IR actualizer of `FIR2IR`
// LL_FIR_DIVERGENCE
// ISSUE: KT-90156, KT-91360
// RUN_PIPELINE_TILL: FIR2IR
// LANGUAGE: +FullValueClasses, +MultiPlatformProjects, +AllowExpectValueClassesWithNoPrimaryConstructor
// IGNORE_FIR_DIAGNOSTICS
// MODULE: m1-common
// FILE: common.kt

expect abstract value class AbstractValueExpect()

expect value class ValueExpect()

expect inline value class InlineExpect

// MODULE: m2-jvm()()(m1-common)
// FILE: JavaAbstractVal.java
public abstract value class JavaAbstractVal {}

// FILE: JavaVal.java
public value class JavaVal {}

// FILE: jvm.kt
actual typealias AbstractValueExpect = JavaAbstractVal

actual typealias ValueExpect = JavaVal

actual typealias <!EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS!>InlineExpect<!> = JavaVal

/* GENERATED_FIR_TAGS: actual, classDeclaration, expect, javaType, primaryConstructor, typeAliasDeclaration, value */
