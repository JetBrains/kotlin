// LANGUAGE: +LateinitVals
// FILE: a.kt

val eager: Int = initialize()

// FILE: b.kt

lateinit val value: String

fun initialize(): Int {
    value = "OK"
    return 1
}

// FILE: main.kt

fun box(): String {
    if (eager != 1) return "FAIL: $eager"
    return value
}
