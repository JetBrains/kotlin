// MODULE: commonMain
// PLATFORM: COMMON
// FILE: pkg/Common.kt
package pkg

expect class ExpectActual {
    companion object {
        fun common(): Int
    }
}

// MODULE: jvmMain()()(commonMain)
// FILE: pkg/Jvm.kt
package pkg

actual class ExpectActual {
    actual companion object {
        actual fun common(): Int = 3

        fun jvmOnly(): Int = 4
    }
}
