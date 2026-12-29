val log = StringBuilder()

fun log(s: String): Int {
    log.append(s).append(';')
    return s.length
}

enum class Mixed(val x: Int) {
    TRIVIAL_LIKE(0),
    FIRST(log("FIRST")),
    SECOND(log("SECOND")) {
        override fun foo() = "SECOND:" + FIRST.name + ":" + THIRD.name
    },
    THIRD(log("THIRD"));

    open fun foo() = name

    init {
        log("init $name")
    }
}

enum class WithNamedArguments(val a: String, val b: String) {
    X(b = log("b").toString(), a = log("a").toString()),
}

fun box(): String {
    if (log.isNotEmpty()) return "FAIL 0: $log"
    if (Mixed.SECOND.foo() != "SECOND:FIRST:THIRD") return "FAIL 1: ${Mixed.SECOND.foo()}"
    val expected = "init TRIVIAL_LIKE;FIRST;init FIRST;SECOND;init SECOND;THIRD;init THIRD;"
    if (log.toString() != expected) return "FAIL 2: $log"
    if (Mixed.entries.map { it.ordinal } != listOf(0, 1, 2, 3)) return "FAIL 5"
    log.clear()
    if (WithNamedArguments.X.a != "1" || WithNamedArguments.X.b != "1") return "FAIL 6"
    if (log.toString() != "b;a;") return "FAIL 7: $log"
    return "OK"
}
