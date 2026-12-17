// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: lib.kt
@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package one

import kotlin.internal.RequireKotlin
import kotlin.internal.RequireKotlinVersionKind

@RequireKotlin("9.9")
class RequiringClass

class ClassWithRequiringConstructor @RequireKotlin("9.9") constructor()

class Members {
    @RequireKotlin("9.9")
    fun memberFunction() {}

    @RequireKotlin("9.9")
    val memberProperty: Int get() = 0
}

@RequireKotlin("9.9")
fun errorFunction() {}

@RequireKotlin("9.9", level = DeprecationLevel.WARNING, message = "Requires a newer Kotlin")
fun warningFunction() {}

@RequireKotlin("9.9", level = DeprecationLevel.HIDDEN)
fun hiddenFunction() {}

@RequireKotlin("9.9", versionKind = RequireKotlinVersionKind.COMPILER_VERSION)
fun compilerVersionFunction() {}

@RequireKotlin("9.9", versionKind = RequireKotlinVersionKind.API_VERSION)
fun apiVersionFunction() {}

@RequireKotlin("1.0")
fun fulfilledFunction() {}

@RequireKotlin("9.9")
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
        @RequireKotlin("9.9")
        fun companionFunction() {}
    }
}

@RequireKotlin("8.8", level = DeprecationLevel.WARNING)
class OuterWithRequirement {
    companion object {
        @RequireKotlin("9.9")
        fun companionFunction() {}
    }
}

annotation class RequiringAnnotationProperty(
    @property:RequireKotlin("9.9")
    val value: Int
)

// MODULE: main(lib)
// FILE: main.kt
package one

fun usage(c: RequiringClass, a: RequiringTypeAlias) {
    RequiringClass()
    ClassWithRequiringConstructor()
    Members().memberFunction()
    Members().memberProperty
    errorFunction()
    warningFunction()
    hiddenFunction()
    compilerVersionFunction()
    apiVersionFunction()
    fulfilledFunction()
    defaultAccessorsProperty
    defaultAccessorsProperty = 1
    customAccessorsProperty
    customAccessorsProperty = 1
}

fun nestedUsage(n: Outer.Nested, a: RequiringAnnotationProperty) {
    n.nestedFunction()
    Outer.companionFunction()
    OuterWithRequirement.companionFunction()
    a.value
}
