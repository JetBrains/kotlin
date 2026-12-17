// IGNORE_FIR_DIAGNOSTICS
// RUN_PIPELINE_TILL: FIR2IR
// ISSUE: KT-92821
// MODULE: m1-common
// FILE: common.kt
<!EXPECT_ACTUAL_IR_INCOMPATIBILITY{JVM}!>expect<!> class MoreInExpect<T>

<!EXPECT_ACTUAL_IR_INCOMPATIBILITY{JVM}!>expect<!> class MoreInActual

// MODULE: m1-jvm()()(m1-common)
// FILE: jvm.kt
class WithoutTypeParameters

class WithTypeParameter<T>

actual typealias <!EXPECT_ACTUAL_INCOMPATIBLE_CLASS_TYPE_PARAMETER_COUNT!>MoreInExpect<!> = WithoutTypeParameters

<!ACTUAL_TYPE_ALIAS_WITH_COMPLEX_SUBSTITUTION!>actual typealias <!EXPECT_ACTUAL_INCOMPATIBLE_CLASS_TYPE_PARAMETER_COUNT!>MoreInActual<!> = WithTypeParameter<String><!>

/* GENERATED_FIR_TAGS: actual, classDeclaration, expect, nullableType, typeAliasDeclaration, typeParameter */
