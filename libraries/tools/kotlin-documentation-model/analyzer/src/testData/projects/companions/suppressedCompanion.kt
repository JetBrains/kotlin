// MODULE: main
// FILE: pkg/SuppressedCompanion.kt
package pkg

class SuppressedCompanion {
    /** @suppress */
    companion object {
        fun suppressed(): Int = 2
    }
}
