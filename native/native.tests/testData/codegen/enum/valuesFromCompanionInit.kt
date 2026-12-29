// The first access to the enum is values(), which initializes the enum class, which initializes the companion,
// which calls values() again.
enum class E {
    A, B;

    companion object {
        val all = values().joinToString() + "|" + entries.joinToString() + "|" + valueOf("B")
    }
}

enum class F(val x: Int) {
    A(1), B(2);

    companion object {
        val all = values().joinToString() + "|" + entries.joinToString() + "|" + valueOf("B")
    }
}

fun box(): String {
    if (E.values().size != 2) return "FAIL 1"
    if (E.all != "A, B|A, B|B") return "FAIL 2: ${E.all}"
    if (F.entries.size != 2) return "FAIL 3"
    if (F.all != "A, B|A, B|B") return "FAIL 4: ${F.all}"
    return "OK"
}
