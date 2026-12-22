// MODULE: lib
// FILE: dependency/Base.kt
package dependency

annotation class PublicApi
annotation class HiddenApi

open class Base {
    @PublicApi
    fun includedInherited(): Int = 1

    @PublicApi
    @HiddenApi
    fun excludedByPriority(): Int = 2
}

// MODULE: main(lib)
// INCLUDE_ANNOTATED_WITH: dependency.PublicApi
// EXCLUDE_ANNOTATED_WITH: dependency.HiddenApi
// FILE: main/Child.kt
package main

import dependency.Base

class Child : Base() {
    fun own(): Int = 3
}
