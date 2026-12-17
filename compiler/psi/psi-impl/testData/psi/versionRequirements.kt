@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package test

import kotlin.internal.RequireKotlin
import kotlin.internal.RequireKotlinVersionKind

@RequireKotlin("9.9")
class RequiringClass @RequireKotlin("9.8", level = DeprecationLevel.WARNING) constructor() {
    @RequireKotlin("9.7", versionKind = RequireKotlinVersionKind.API_VERSION, errorCode = 42)
    constructor(i: Int) : this()

    @RequireKotlin("9.9")
    fun memberFunction() {}

    @RequireKotlin("9.9")
    val memberProperty: Int get() = 0

    fun noRequirements() {}
}

@RequireKotlin("9.9")
object RequiringObject

@RequireKotlin("9.9", message = "Requires a newer compiler", versionKind = RequireKotlinVersionKind.COMPILER_VERSION)
@RequireKotlin("9.8", level = DeprecationLevel.HIDDEN)
fun repeatedRequirements() {}

@RequireKotlin("9.9.1")
var defaultAccessorsProperty: Int = 0

@RequireKotlin("9.9")
var customAccessorsProperty: Int
    get() = 0
    set(value) {}

@RequireKotlin("9.9")
typealias RequiringTypeAlias = Int

class Outer {
    @RequireKotlin("9.9")
    class Nested {
        @RequireKotlin("9.8")
        fun nestedFunction() {}
    }

    companion object {
        @RequireKotlin("9.7")
        fun companionFunction() {}
    }
}

annotation class RequiringAnnotationProperty(
    @property:RequireKotlin("9.9")
    val value: Int,
    val noRequirements: Int,
)
