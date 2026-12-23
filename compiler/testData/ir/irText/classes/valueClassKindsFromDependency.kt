// ISSUE: KT-91360
// WORKS_WHEN_VALUE_CLASS
// WITH_STDLIB
// LANGUAGE: +FullValueClasses
// SKIP_KT_DUMP
// DUMP_IR_DIFFERENCE: JVM, JKLIB, WASM_JS
//   K/JVM: classes InlineValue and OptionalJvmInlineValue have extra JvmInline annotation
//   K/JKlib: only class OptionalJvmInlineValue has extra JvmInline annotation, it is not added to class InlineValue read from a klib
//   K/Wasm: each class has extra fake override of the internal property `_hashCode` of `kotlin.Any`

// MODULE: lib
// FILE: lib.kt
inline value class InlineValue(val x: Int)

OPTIONAL_JVM_INLINE_ANNOTATION
value class OptionalJvmInlineValue(val x: Int)

value class FullValue(val x: Int)

// MODULE: main(lib)
// DUMP_EXTERNAL_CLASS: InlineValue
// DUMP_EXTERNAL_CLASS: OptionalJvmInlineValue
// DUMP_EXTERNAL_CLASS: FullValue
// FILE: main.kt
fun use(inlineValue: InlineValue, optionalJvmInlineValue: OptionalJvmInlineValue, fullValue: FullValue) {}
