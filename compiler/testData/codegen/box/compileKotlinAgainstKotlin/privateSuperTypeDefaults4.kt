// MODULE: lib
// FILE: Z.kt
package z

private interface I {
    fun f(s: String = "Fail") = s
    fun o() = "O"
    fun k() = "K"
}

class Z1 : I

class Z2 : I

// MODULE: main(lib)
// FILE: box.kt
import z.Z1
import z.Z2

fun box() = Z1().o() + Z2().k()
