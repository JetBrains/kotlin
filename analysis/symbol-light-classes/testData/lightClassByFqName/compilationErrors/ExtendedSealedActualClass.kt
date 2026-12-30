// common.pack.ClassToCheck
// JVM_TARGET: 17
// LANGUAGE: +MultiPlatformProjects
// MODULE: common
// TARGET_PLATFORM: Common
// FILE: common.kt
package common.pack

expect sealed class ClassToCheck

internal class CommonImpl : ClassToCheck()

// MODULE: main()()(common)
// JVM_TARGET: 17
// MAIN_MODULE
// FILE: jvm.kt
package common.pack

actual sealed class ClassToCheck

internal class JvmImpl : ClassToCheck()
