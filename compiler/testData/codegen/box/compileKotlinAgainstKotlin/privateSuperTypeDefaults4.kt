// Fails to link on Native with caches: no accessor to `Z2.k` is exported from the cache of the lib module.
// IGNORE_NATIVE: cacheMode=STATIC_EVERYWHERE
// IGNORE_NATIVE: cacheMode=STATIC_PER_FILE_EVERYWHERE
// IGNORE_NATIVE: cacheMode=STATIC_USE_HEADERS_EVERYWHERE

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
