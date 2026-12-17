// MODULE: main
// INCLUDE: api.**
// FILE: api/Base.kt
package api

open class Base {
    fun inherited() {}
}

// FILE: impl/Child.kt
package impl

import api.Base

class Child : Base() {
    fun own() {}
}
