// MODULE: lib
// FILE: lib.kt
package lib

enum class Trivial { A, B }

enum class NonTrivial(val x: String) {
    A("a"), B("b") {
        override fun foo() = "B" + A.x
    };

    open fun foo() = x
}

inline fun inlineAccess() = Trivial.B.name + NonTrivial.B.foo()

// MODULE: main(lib)
// FILE: main.kt
import lib.*
import kotlin.enums.enumEntries

fun box(): String {
    if (Trivial.A.ordinal != 0 || Trivial.valueOf("B") !== Trivial.B) return "FAIL 1"
    if (NonTrivial.B.foo() != "Ba") return "FAIL 2"
    if (inlineAccess() != "BBa") return "FAIL 3: ${inlineAccess()}"
    if (enumValues<NonTrivial>().size != 2 || enumEntries<Trivial>().size != 2) return "FAIL 4"
    return "OK"
}
