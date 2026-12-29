// Each enum is accessed for the first time through `entries` or `values()`, before any entry is read directly.

// All entries are trivial: the enum class has nothing to initialize.
enum class Trivial { A, B, C }

enum class WithFields(val x: Int) { A(1), B(2), C(3) }

enum class WithBodies {
    A { override fun f() = "a" },
    B { override fun f() = "b" };

    abstract fun f(): String
}

fun box(): String {
    val trivial = Trivial.entries.joinToString { it.name }
    if (trivial != "A, B, C") return "FAIL Trivial.entries: $trivial"
    if (Trivial.A !== Trivial.entries[0]) return "FAIL Trivial identity"

    val withFields = WithFields.values().joinToString { "${it.name}=${it.x}" }
    if (withFields != "A=1, B=2, C=3") return "FAIL WithFields.values(): $withFields"
    if (WithFields.C !== WithFields.entries[2]) return "FAIL WithFields identity"

    val withBodies = WithBodies.entries.joinToString { it.f() }
    if (withBodies != "a, b") return "FAIL WithBodies.entries: $withBodies"
    if (WithBodies.valueOf("B") !== WithBodies.B) return "FAIL WithBodies.valueOf"

    return "OK"
}
