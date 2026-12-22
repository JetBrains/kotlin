// LANGUAGE: +RichErrors
// WITH_STDLIB

// The overloads reference union types, so each is split into a hidden wrapper and a private `-impl` function.
// @JvmName separates the wrappers, and must also keep the `-impl` functions apart.

error class Err

@JvmName("fInts")
fun f(x: List<Int | Err>): String = "ints"

@JvmName("fStrings")
fun f(x: List<String | Err>): String = "strings"

class C {
    @JvmName("gInts")
    fun g(x: List<Int | Err>): String = "ints"

    @JvmName("gStrings")
    fun g(x: List<String | Err>): String = "strings"
}

fun box(): String {
    if (f(listOf<Int | Err>(1)) != "ints") return "Fail 1"
    if (f(listOf<String | Err>("a")) != "strings") return "Fail 2"
    if (C().g(listOf<Int | Err>(1)) != "ints") return "Fail 3"
    if (C().g(listOf<String | Err>("a")) != "strings") return "Fail 4"
    return "OK"
}
