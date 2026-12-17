// MODULE: commonMain
// PLATFORM: COMMON
// FILE: sample/Common.kt
package sample

expect class A()

// MODULE: jvmMain()()(commonMain)
// FILE: sample/Jvm.kt
package sample

/**
 * @constructor some doc
 */
actual class A()
