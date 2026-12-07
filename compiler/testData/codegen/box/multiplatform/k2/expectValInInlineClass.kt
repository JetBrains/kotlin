// LANGUAGE: +MultiPlatformProjects
// IGNORE_BACKEND: JVM
// IGNORE_HMPP: JVM

// MODULE: common
// FILE: common.kt

expect inline value class Wrapper(val obj: Any) {
    val prop: String // [PROPERTY_WITH_BACKING_FIELD_INSIDE_VALUE_CLASS] Value class cannot have properties with backing fields
}

// MODULE: main()()(common)
// FILE: test.kt

actual inline value class Wrapper(val obj: Any) {
    actual val prop: String
        get() = "OK"
}

fun box(): String = Wrapper("").prop
