// IGNORE_FIR_DIAGNOSTICS
// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-88973
// MODULE: m1-common
// FILE: common.kt
package pkg

class Foo

// FILE: common2.kt
import pkg.Foo

<!EXPECT_ACTUAL_IR_INCOMPATIBILITY{JVM}!>expect<!> val fooVal: Foo
<!EXPECT_ACTUAL_IR_INCOMPATIBILITY{JVM}!>expect<!> fun fooWithUnimportedReturn(): Foo
<!EXPECT_ACTUAL_IR_INCOMPATIBILITY{JVM}!>expect<!> fun barWithUnimportedReturn(): List<Foo>
<!EXPECT_ACTUAL_IR_INCOMPATIBILITY{JVM}!>expect<!> fun bazWithResolvedReturn(): String

// MODULE: m1-jvm()()(m1-common)
// FILE: jvm.kt

actual val <!EXPECT_ACTUAL_INCOMPATIBLE_RETURN_TYPE!>fooVal<!>: <!UNRESOLVED_REFERENCE!>Foo<!> = <!UNRESOLVED_REFERENCE!>Foo<!>()
actual fun <!EXPECT_ACTUAL_INCOMPATIBLE_RETURN_TYPE!>fooWithUnimportedReturn<!>(): <!UNRESOLVED_REFERENCE!>Foo<!> { return <!UNRESOLVED_REFERENCE!>Foo<!>() }
actual fun <!EXPECT_ACTUAL_INCOMPATIBLE_RETURN_TYPE!>barWithUnimportedReturn<!>(): List<<!UNRESOLVED_REFERENCE!>Foo<!>> { return <!UNRESOLVED_REFERENCE!>listOf<!>() }
actual fun <!EXPECT_ACTUAL_INCOMPATIBLE_RETURN_TYPE!>bazWithResolvedReturn<!>(): Int = 1

/* GENERATED_FIR_TAGS: actual, classDeclaration, expect, functionDeclaration, integerLiteral, propertyDeclaration */
