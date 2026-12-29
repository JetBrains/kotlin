// LANGUAGE: +LateinitVals
// FILE: log.kt

var log = ""

// FILE: value.kt

lateinit val value: Int

val initializedWithEffect: Unit = run { log += "initializedWithEffect initialized" }

// FILE: main.kt

fun box(): String {
    if (log != "") return "FAIL before: $log"
    value = 0
    if (log != "initializedWithEffect initialized") return "FAIL after: $log"
    return "OK"
}
