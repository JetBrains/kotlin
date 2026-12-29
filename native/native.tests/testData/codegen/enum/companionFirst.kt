enum class E(val x: Int) {
    A(1), B(2);

    companion object {
        val all = values().joinToString() + "|" + entries.joinToString()
        fun foo() = all
    }
}

enum class G {
    A, B;

    companion object {
        val all = values().joinToString() + "|" + entries.joinToString()
    }
}

fun box(): String {
    if (E.foo() != "A, B|A, B") return "FAIL 1: ${E.foo()}"
    if (G.all != "A, B|A, B") return "FAIL 2: ${G.all}"
    return "OK"
}
