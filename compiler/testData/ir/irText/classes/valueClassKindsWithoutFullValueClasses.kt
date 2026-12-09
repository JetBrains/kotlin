// ISSUE: KT-91360
// WORKS_WHEN_VALUE_CLASS
// WITH_STDLIB
// LANGUAGE: -FullValueClasses
// DUMP_IR_DIFFERENCE: JVM
//   K/JVM: class OptionalJvmInlineValue has extra JvmInline annotation

inline class LegacyInline(val x: Int)

OPTIONAL_JVM_INLINE_ANNOTATION
value class OptionalJvmInlineValue(val x: Int)
