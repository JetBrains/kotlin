// IGNORE_BACKEND: JVM

// Fails to link on Native with caches: no accessors to `A.f` and `B.f` are exported from the cache of the lib module.
// IGNORE_NATIVE: cacheMode=STATIC_EVERYWHERE
// IGNORE_NATIVE: cacheMode=STATIC_PER_FILE_EVERYWHERE
// IGNORE_NATIVE: cacheMode=STATIC_USE_HEADERS_EVERYWHERE

// MODULE: lib
// FILE: Z.kt
package z

private interface I {
    fun f(s: String = "O") = s
    fun g(s: String = "K"): String
}

open class A : I {
    override fun g(s: String) = s
}

class B : A()

// MODULE: main(lib)
// FILE: box.kt
import z.A
import z.B

fun box(): String {
    val s = B().f() + B().g() + B().f("O") + B().g("K") + A().f() + A().g() + A().f("O") + A().g("K")
    return if (s == "OKOKOKOK") "OK" else "Fail: $s"
}
