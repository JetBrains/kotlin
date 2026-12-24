// LANGUAGE: +LateinitVals

open class Top {
    open lateinit val value: String

    fun read(): String = value
}

open class Middle : Top()

class Bottom : Middle() {
    override var value: String
        get() = super.value
        set(newValue) {
            super.value = newValue
        }
}

fun box(): String {
    val middle: Middle = Bottom()
    try {
        middle.value
        return "FAIL: no exception on reading the unassigned property"
    } catch (e: Throwable) {
    }

    middle.value = "OK"
    try {
        middle.value = "again"
        return "FAIL: no exception on the second assignment"
    } catch (e: Throwable) {
    }
    if (middle.value != "OK") return "FAIL: ${middle.value}"
    return middle.read()
}
