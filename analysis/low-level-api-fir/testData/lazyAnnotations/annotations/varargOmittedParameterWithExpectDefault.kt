// ISSUE: KT-92231
// LANGUAGE: +MultiPlatformProjects

// MODULE: common
// TARGET_PLATFORM: Common
// FILE: Common.kt
expect annotation class WithExpectDefault(vararg val value: String = ["foo"])
expect annotation class WithoutExpectDefault(vararg val value: String)

// MODULE: jvm()()(common)
// QUERY: annotations
// TARGET_PLATFORM: JVM
// FILE: Jvm.kt
actual annotation class WithExpectDefault(actual vararg val value: String)
actual annotation class WithoutExpectDefault(actual vararg val value: String)

@WithExpectDefault
@WithoutExpectDefault
class <caret>Foo
