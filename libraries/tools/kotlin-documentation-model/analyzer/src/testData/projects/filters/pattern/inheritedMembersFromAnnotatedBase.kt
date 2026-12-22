// MODULE: main
// EXCLUDE_ANNOTATED_WITH: test.HiddenApi
// FILE: test/Child.kt
package test

annotation class HiddenApi

@HiddenApi
open class Base {
    fun inherited(): Int = 1

    @HiddenApi
    fun annotatedInherited(): Int = 2
}

class Child : Base() {
    fun own(): Int = 3
}
