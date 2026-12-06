// LANGUAGE: +MultiPlatformProjects
// TARGET_BACKEND: JVM
// ISSUE: KT-51969
// WITH_STDLIB

// MODULE: common
// FILE: expect.kt

expect inline value class ExpectValue(val x: String)

// MODULE: main()()(common)
// FILE: actual.kt

@JvmInline
actual value class ExpectValue actual constructor(actual val x: String)

fun box() = ExpectValue("OK").x
