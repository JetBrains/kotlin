// MODULE: commonMain
// PLATFORM: COMMON
// FILE: sample/Common.kt
package sample

/**
 * @constructor Common Description
 */
expect class A() {
    /**
     * Common Description
     */
    fun foo()

    /**
     * Common Description
     */
    fun bar()
}

// MODULE: jvmMain()()(commonMain)
// FILE: sample/Jvm.kt
package sample

actual class A actual constructor() {
    actual fun foo() {}

    /**
     * Platform Description
     */
    actual fun bar() {}
}
