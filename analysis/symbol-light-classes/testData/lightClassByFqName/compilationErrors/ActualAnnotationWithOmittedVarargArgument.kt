// Foo
// ISSUE: KT-92231, KT-92576
// LANGUAGE: +MultiPlatformProjects
// MODULE: common
// TARGET_PLATFORM: Common
// FILE: common.kt
expect annotation class WithExpectDefault(vararg val value: String = ["foo"])
expect annotation class WithoutExpectDefault(vararg val value: String)

// MODULE: jvm()()(common)
// TARGET_PLATFORM: JVM
// MAIN_MODULE
// FILE: jvm.kt
actual annotation class WithExpectDefault(actual vararg val value: String)
actual annotation class WithoutExpectDefault(actual vararg val value: String)

@WithExpectDefault
@WithoutExpectDefault
class Foo
