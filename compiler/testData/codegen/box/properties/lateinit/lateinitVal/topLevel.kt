// LANGUAGE: +LateinitVals

lateinit val value: String

fun box(): String {
    value = "OK"
    return value
}
