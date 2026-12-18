// LANGUAGE: +MultiPlatformProjects, +FullValueClasses
// WORKS_WHEN_VALUE_CLASS
// CHECK_BYTECODE_LISTING

// MODULE: common
// FILE: common.kt

expect inline value class Value1(val x: Char)
expect value class Value2(x: Char) {
    val x: Char
}

// MODULE: main()()(common)
// FILE: test.kt

actual inline value class Value1 actual constructor(val x: Char)
actual value class Value2 actual constructor(actual val x: Char)

fun box() = Value1('O').x.toString() + Value2('K').x
