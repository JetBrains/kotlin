// TARGET_BACKEND: JVM

class A {
    var condition = true
    fun check(other: A?) {
        when (condition) {
            true -> {
                other!!.condition
                println()
            }
            else -> {}
        }
    }
}

fun box(): String {
    try {
        A().check(null)
    } catch (_: NullPointerException) {
        return "OK"
    }
    return "FAIL"
}
