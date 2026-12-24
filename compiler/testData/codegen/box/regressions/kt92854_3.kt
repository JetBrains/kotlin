// TARGET_BACKEND: JVM

class A {
    var condition = true
    fun check(other: A?) {
        while (condition) {
            other!!.condition
            condition = false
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
