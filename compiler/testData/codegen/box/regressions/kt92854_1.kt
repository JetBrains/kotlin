// TARGET_BACKEND: JVM

class A {
    var condition = true
    fun check(other: A?) {
        if (condition) {
            other!!.condition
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
