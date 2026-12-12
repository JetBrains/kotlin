// ISSUE: KT-86965

private var log = ""

private interface Node {
    val next: Node?
    val value: Int
}

private open class Base(private val nextNode: Node?, private val intValue: Int) : Node {
    override val next: Node?
        get() {
            log += "n"
            return nextNode
        }

    override val value: Int
        get() {
            log += "v"
            return intValue
        }
}

private class Child(next: Node?, value: Int) : Base(next, value)

private fun source(node: Node?): Node? {
    log += "r"
    return node
}

private fun fallback(): Int {
    log += "f"
    return -1
}

private fun read(node: Node?): Int = source(node)?.next?.value?.inc() ?: fallback()

private fun Int.consume() {
    log += "c$this;"
}

private fun consumeChain(node: Node?) {
    source(node)?.next?.value?.consume()
}

private fun discardChain(node: Node?) {
    source(node)?.next?.value?.inc()
}

private fun checkStatementCase(node: Node?, expectedLog: String, discarded: Boolean): String {
    log = ""
    if (discarded) discardChain(node) else consumeChain(node)
    return if (log == expectedLog) "OK" else "Fail statement discarded=$discarded: $log, expected $expectedLog"
}

private fun checkCase(node: Node?, expected: Int, expectedLog: String): String {
    log = ""
    val actual = read(node)
    if (actual != expected || log != expectedLog) return "Fail chain: $actual/$log, expected $expected/$expectedLog"
    return "OK"
}

fun box(): String {
    var result = checkCase(null, -1, "rf")
    if (result != "OK") return result
    result = checkCase(Child(null, 0), -1, "rnf")
    if (result != "OK") return result
    val node = Child(Child(null, 41), 0)
    result = checkCase(node, 42, "rnv")
    if (result != "OK") return result
    result = checkStatementCase(null, "r", false)
    if (result != "OK") return result
    result = checkStatementCase(Child(null, 0), "rn", false)
    if (result != "OK") return result
    result = checkStatementCase(node, "rnvc41;", false)
    if (result != "OK") return result
    result = checkStatementCase(null, "r", true)
    if (result != "OK") return result
    result = checkStatementCase(Child(null, 0), "rn", true)
    if (result != "OK") return result
    return checkStatementCase(node, "rnv", true)
}
