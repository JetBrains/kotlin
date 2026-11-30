// LANGUAGE: +LateinitVals

class Box<T> {
    lateinit val value: T
}

fun <T> fill(box: Box<T>, value: T) {
    box.value = value
}

fun box(): String {
    val stringBox = Box<String>()
    fill(stringBox, "text")
    if (stringBox.value != "text") return "FAIL string: ${stringBox.value}"

    val intBox = Box<Int>()
    intBox.value = 42
    if (intBox.value != 42) return "FAIL int: ${intBox.value}"

    return "OK"
}
