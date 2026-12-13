// LANGUAGE: +CompanionBlocks
// WITH_STDLIB

// MODULE: lib
// FILE: lib.kt
annotation class Anno(val value: String = DEFAULT, val number: Int = NUMBER) {
    companion {
        const val DEFAULT = "default"
        const val NUMBER = 42
    }
}

// MODULE: main(lib)
// FILE: main.kt
@Anno(Anno.DEFAULT + "!", Anno.NUMBER + 1)
fun annotated() {}

fun box(): String {
    if (Anno.DEFAULT + Anno.NUMBER != "default42") return "fail: consts"

    val defaults = Anno()
    if (defaults.value != Anno.DEFAULT || defaults.number != Anno.NUMBER) return "fail: defaults: $defaults"
    if (defaults != Anno(Anno.DEFAULT, Anno.NUMBER)) return "fail: equals"
    if (defaults.hashCode() != Anno(Anno.DEFAULT, Anno.NUMBER).hashCode()) return "fail: hashCode"
    if (defaults == Anno(Anno.DEFAULT + "!")) return "fail: not equals"

    val string = defaults.toString()
    if ("DEFAULT" in string || "NUMBER" in string) return "fail: toString contains companion block properties: $string"

    return "OK"
}
