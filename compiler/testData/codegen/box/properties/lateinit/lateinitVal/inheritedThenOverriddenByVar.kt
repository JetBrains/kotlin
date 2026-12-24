// LANGUAGE: +LateinitVals

open class Top {
    open lateinit val value: String

    fun read(): String = value
}

open class Middle : Top()

class Bottom : Middle() {
    override var value: String = "initial"
}

fun box(): String {
    val middle: Middle = Bottom()
    if (middle.read() != "initial") return "FAIL: ${middle.read()}"
    middle.value = "first"
    middle.value = "OK"
    return middle.read()
}
