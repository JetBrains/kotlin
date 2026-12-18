// LL_FIR_DIVERGENCE
// The compiler reports ACTUAL_ANNOTATIONS_NOT_MATCH_EXPECT in the IR actualizer, which the frontend errors don't let it reach,
// while Analysis API reports it in the frontend
// LL_FIR_DIVERGENCE
// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +FullValueClasses +MultiPlatformProjects
// JVM_TARGET: 28
// ENABLE_JVM_PREVIEW
// JDK_KIND: FULL_JDK_21
// WITH_STDLIB
// OPT_IN: kotlin.ExperimentalValueClassesApi
// MODULE: common
// FILE: common.kt

@WillBecomeValue
expect class <!ABSENCE_OF_PRIMARY_CONSTRUCTOR_FOR_WILL_BECOME_VALUE_CLASS!>ExpectWillBecomeValueClassActualTypeAliasToJavaValueClass<!>

@WillBecomeValue
expect abstract class ExpectWillBecomeValueAbstractClassActualTypeAliasToJavaAbstractValueClass

// MODULE: platform()()(common)
// FILE: JavaVal.java

public value class JavaVal {}

// FILE: JavaAbstractVal.java

public abstract value class JavaAbstractVal {}

// FILE: platform.kt

actual typealias <!ACTUAL_ANNOTATIONS_NOT_MATCH_EXPECT, EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS!>ExpectWillBecomeValueClassActualTypeAliasToJavaValueClass<!> = JavaVal

actual typealias <!ACTUAL_ANNOTATIONS_NOT_MATCH_EXPECT, EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS!>ExpectWillBecomeValueAbstractClassActualTypeAliasToJavaAbstractValueClass<!> = JavaAbstractVal

/* GENERATED_FIR_TAGS: actual, classDeclaration, expect, javaType, typeAliasDeclaration */
