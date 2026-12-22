// MODULE: common
// PLATFORM: COMMON
// INCLUDE_ANNOTATED_WITH: test.PublicApi
// EXCLUDE_ANNOTATED_WITH: test.HiddenApi
// FILE: test/Base.kt
package test

annotation class PublicApi
annotation class HiddenApi

open class Base {
    @PublicApi
    fun includedInherited(): Int = 1

    @PublicApi
    @HiddenApi
    fun excludedByPriority(): Int = 2
}

// MODULE: jvm()()(common)
// FILE: test/Child.kt
package test

class Child : Base() {
    fun own(): Int = 3
}
