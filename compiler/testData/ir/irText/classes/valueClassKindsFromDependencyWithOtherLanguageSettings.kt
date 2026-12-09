// ISSUE: KT-91360
// WORKS_WHEN_VALUE_CLASS
// WITH_STDLIB
// SKIP_KT_DUMP
// DUMP_IR_DIFFERENCE: JVM, JKLIB, WASM_JS
//   K/JVM and K/JKlib: class InlineValue has extra JvmInline annotation
//   K/Wasm: class InlineValue has extra fake override of the internal property `_hashCode` of `kotlin.Any`

// MODULE: lib
// LANGUAGE: -FullValueClasses
// FILE: lib.kt
OPTIONAL_JVM_INLINE_ANNOTATION
value class InlineValue(val x: Int)

// MODULE: main(lib)
// LANGUAGE: +FullValueClasses
// DUMP_EXTERNAL_CLASS: InlineValue
// FILE: main.kt
value class FullValue(val x: Int)

fun use(inlineValue: InlineValue, fullValue: FullValue) {}
