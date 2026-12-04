// LANGUAGE: +LateinitVals

class Box<T> {
    lateinit val value: T
}

fun box(): String {
    val nullableBox = Box<String?>()
    nullableBox.value = null
    if (nullableBox.value != null) return "FAIL: ${nullableBox.value}"
    return "OK"
}
