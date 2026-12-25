// ISSUE: KT-91360
// LANGUAGE: +MultiPlatformProjects, +FullValueClasses, +AllowExpectValueClassesWithNoPrimaryConstructor
// CHECK_BYTECODE_LISTING

// MODULE: common
// FILE: common.kt

expect inline value class WithConstructor(val x: String)

expect inline value class NoConstructor

expect inline value class WithMember {
    fun member(): String
}

fun takeWithConstructor(value: WithConstructor): String = value.x

fun passNoConstructor(value: NoConstructor): NoConstructor = value

fun takeWithMember(value: WithMember?): String = value?.member() ?: "null"

fun <T> generic(value: T): T = value

// MODULE: main()()(common)
// FILE: test.kt

actual inline value class WithConstructor actual constructor(actual val x: String)

actual inline value class NoConstructor(val x: String)

actual inline value class WithMember(val x: String) {
    actual fun member(): String = x
}

fun box(): String {
    if (takeWithConstructor(WithConstructor("a")) != "a") return "FAIL 1"
    if (passNoConstructor(NoConstructor("b")).x != "b") return "FAIL 2"
    if (takeWithMember(WithMember("c")) != "c") return "FAIL 3"
    if (takeWithMember(null) != "null") return "FAIL 4"
    if (generic(NoConstructor("d")).x != "d") return "FAIL 5"
    if (generic<Any>(WithMember("e")) != WithMember("e")) return "FAIL 6"
    return "OK"
}
