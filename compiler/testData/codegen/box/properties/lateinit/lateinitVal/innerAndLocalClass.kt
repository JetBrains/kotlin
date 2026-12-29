// LANGUAGE: +LateinitVals

class Outer(val prefix: String) {
    inner class Inner {
        lateinit val value: String

        fun read(): String = prefix + value
    }
}

fun box(): String {
    class Local(val suffix: String) {
        lateinit val value: String

        fun read(): String = value + suffix
    }

    val inner = Outer("O").Inner()
    inner.value = ""
    val local = Local("K")
    local.value = ""
    return inner.read() + local.read()
}
