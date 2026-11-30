// The dispatch receiver of an inherited fake override has the type of the private interface.
// DISABLE_IR_VISIBILITY_CHECKS: ANY

// Fails to link on Native with caches: no accessor to `I.k` and `I`'s type info are exported from the cache of the lib module.
// IGNORE_NATIVE: cacheMode=STATIC_EVERYWHERE
// IGNORE_NATIVE: cacheMode=STATIC_PER_FILE_EVERYWHERE
// IGNORE_NATIVE: cacheMode=STATIC_USE_HEADERS_EVERYWHERE

// MODULE: lib
// FILE: Z.kt
package z

private interface I {
    fun k() = "K"
}

open class Z : I {
    val o = "O"
}

fun callK(x: Any) = if (x is I) x.k() else "Fail"

// FILE: X.kt
package z

class X : Z()

// MODULE: main(lib)
// FILE: box.kt
import z.*

class Y : Z()

fun box(): String {
    val s = X().run { o + k() } + callK(X()) + Y().run { o + k() } + callK(Y())
    return if (s == "OKKOKK") "OK" else "Fail: $s"
}
