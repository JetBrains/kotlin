// MODULE: main
// EXCLUDE: hidden.**
// FILE: hidden/Base.kt
package hidden

open class Base {
    fun inherited() {}
}

// FILE: visible/Child.kt
package visible

import hidden.Base

class Child : Base() {
    fun own() {}
}
