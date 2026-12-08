// CORRECT_ERROR_TYPES

@file:Suppress("UNRESOLVED_REFERENCE")
package test

import com.example.Generated

annotation class Anno(val value: String)

class C(@Generated @Anno("ctor") val p: Int) {
    // The stub has no arguments for `Qualified`, as its parameters are unknown
    fun f(@Generated a: String, @com.example.Qualified("x") b: Int) {}

    fun String.ext(@Generated a: Int) {}

    var prop: String = ""
        set(@Generated value) {}

    inner class Inner(@Generated q: String)
}

enum class E(@Generated val e: Int) {
    A(1)
}
