// MODULE: main
// INCLUDE_ANNOTATED_WITH: test.PublicApi
// FILE: test/Child.kt
package test

annotation class PublicApi

open class Base {
    fun inheritedFunction(): Int = 1

    val inheritedProperty: Int = 1
}

@PublicApi
class Child : Base() {
    fun own(): Int = 2
}
