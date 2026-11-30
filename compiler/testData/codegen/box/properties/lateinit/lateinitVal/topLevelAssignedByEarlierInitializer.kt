// LANGUAGE: +LateinitVals

val eager: Int = initialize()

lateinit val value: String

fun initialize(): Int {
    value = "OK"
    return 1
}

fun box(): String {
    if (eager != 1) return "FAIL: $eager"
    return value
}
