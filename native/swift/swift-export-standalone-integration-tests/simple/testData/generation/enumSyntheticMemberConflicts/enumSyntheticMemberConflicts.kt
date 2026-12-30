// KIND: STANDALONE
// MODULE: main
// FILE: main.kt

enum class WithRawValueProperty(val rawValue: String) {
    A("a"),
}

enum class WithRawValueFunction {
    A;

    fun rawValue(): String = name
    fun rawValue(prefix: String): String = prefix + name
}

enum class WithDescriptionFunction {
    A;

    fun description(): String = name
    fun description(prefix: String): String = prefix + name
}

class NotAnEnum(val rawValue: String)
