// RUN_PIPELINE_TILL: CODEGEN
// LANGUAGE: +MultiPlatformProjects +FullValueClasses +AllowExpectValueClassesWithNoPrimaryConstructor
// ISSUE: KT-91360
// IGNORE_FIR_DIAGNOSTICS
// WITH_STDLIB

// MODULE: lib
// FILE: lib.kt
package lib

inline value class LibInlineValue(val x: Int)
value class LibValue(val x: Int)

// MODULE: common
// FILE: exp.kt
package p

expect inline value class E_inline_value_A_inline_value(val x: Int)
<!EXPECT_ACTUAL_IR_INCOMPATIBILITY{WASM}!>expect<!> inline value class E_inline_value_A_value(val x: Int)
<!EXPECT_ACTUAL_IR_INCOMPATIBILITY{WASM}!>expect<!> value class E_value_A_inline_value(val x: Int)
expect value class E_value_A_value(val x: Int)

expect inline value class E_inline_value_no_constructor_A_inline_value
<!EXPECT_ACTUAL_IR_INCOMPATIBILITY{WASM}!>expect<!> inline value class E_inline_value_no_constructor_A_value
<!EXPECT_ACTUAL_IR_INCOMPATIBILITY{WASM}!>expect<!> value class E_value_no_constructor_A_inline_value
expect value class E_value_no_constructor_A_value

expect inline value class E_inline_value_A_typealias_to_inline_value(val x: Int)
<!EXPECT_ACTUAL_IR_INCOMPATIBILITY{WASM}!>expect<!> inline value class E_inline_value_A_typealias_to_value(val x: Int)
<!EXPECT_ACTUAL_IR_INCOMPATIBILITY{WASM}!>expect<!> value class E_value_A_typealias_to_inline_value(val x: Int)
expect value class E_value_A_typealias_to_value(val x: Int)

// MODULE: wasm(lib)()(common)
// FILE: act.kt
package p

actual inline value class E_inline_value_A_inline_value actual constructor(actual val x: Int)
actual value class <!EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS!>E_inline_value_A_value<!> actual constructor(actual val x: Int)
actual inline value class <!EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS!>E_value_A_inline_value<!> actual constructor(actual val x: Int)
actual value class E_value_A_value actual constructor(actual val x: Int)

actual inline value class E_inline_value_no_constructor_A_inline_value(val x: Int)
actual value class <!EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS!>E_inline_value_no_constructor_A_value<!>(val x: Int)
actual inline value class <!EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS!>E_value_no_constructor_A_inline_value<!>(val x: Int)
actual value class E_value_no_constructor_A_value(val x: Int)

actual typealias E_inline_value_A_typealias_to_inline_value = lib.LibInlineValue
actual typealias <!EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS!>E_inline_value_A_typealias_to_value<!> = lib.LibValue
actual typealias <!EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS!>E_value_A_typealias_to_inline_value<!> = lib.LibInlineValue
actual typealias E_value_A_typealias_to_value = lib.LibValue
