// ISSUE: KT-86965

private var finallyLog = ""

private class Marker : RuntimeException()

private fun returnFromChain(value: String?): Int {
    try {
        return value?.length?.inc() ?: return -1
    } finally {
        finallyLog += "F"
    }
}

private fun throwFromChain(value: String?): Int {
    try {
        return value?.length?.inc() ?: throw Marker()
    } finally {
        finallyLog += "F"
    }
}

private fun observe(block: () -> Int): String {
    finallyLog = ""
    val result = try {
        block().toString()
    } catch (e: Marker) {
        "marker"
    }
    return "$result/$finallyLog"
}

private fun checkCase(value: String?, throwing: Boolean, expected: String): String {
    val actual = observe { if (throwing) throwFromChain(value) else returnFromChain(value) }
    return if (actual == expected) "OK" else "Fail: $actual, expected $expected"
}

fun box(): String {
    var result = checkCase(null, false, "-1/F")
    if (result != "OK") return result
    result = checkCase("x", false, "2/F")
    if (result != "OK") return result
    result = checkCase(null, true, "marker/F")
    if (result != "OK") return result
    return checkCase("x", true, "2/F")
}
