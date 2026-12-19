// LANGUAGE: +LateinitVals

class Holder {
    lateinit val value: String

    constructor(value: String) {
        this.value = value
    }

    constructor(number: Int) : this(number.toString())
}

fun box(): String {
    val holder = Holder(42)
    if (holder.value != "42") return "FAIL: ${holder.value}"
    return "OK"
}
