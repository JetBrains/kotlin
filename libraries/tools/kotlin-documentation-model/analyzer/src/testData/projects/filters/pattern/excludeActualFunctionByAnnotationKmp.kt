// MODULE: common
// PLATFORM: COMMON
// EXCLUDE_ANNOTATED_WITH: test.SuppressMe
// FILE: test/Common.kt
package test

annotation class SuppressMe

expect fun f(): String

// MODULE: jvm()()(common)
// FILE: test/Jvm.kt
package test

@SuppressMe
actual fun f(): String = "jvm"

// MODULE: native()()(common)
// PLATFORM: NATIVE
// FILE: test/Native.kt
package test

actual fun f(): String = "native"
