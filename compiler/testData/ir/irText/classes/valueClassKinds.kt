// ISSUE: KT-91360
// WORKS_WHEN_VALUE_CLASS
// WITH_STDLIB
// LANGUAGE: +FullValueClasses
// DUMP_IR_DIFFERENCE: JVM
//   K/JVM: class OptionalJvmInlineValue has extra JvmInline annotation

inline class LegacyInline(val x: Int)

inline value class InlineValue(val x: Int)

value inline class ValueInline(val x: Int)

OPTIONAL_JVM_INLINE_ANNOTATION
value class OptionalJvmInlineValue(val x: Int)

value class FullValue(val x: Int)

value class FullValueWithTwoFields(val x: Int, val y: String)

class Regular(val x: Int)
