// MODULE: lib
// FILE: lib.kt
@file:OptIn(kotlin.experimental.ExperimentalNativeApi::class, kotlin.experimental.ExperimentalObjCRefinement::class)

package hiddenfromc

import kotlin.native.CName
import kotlin.native.HiddenFromC
import kotlin.native.HidesFromC

@HidesFromC
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY)
@Retention(AnnotationRetention.BINARY)
annotation class CInternal

@HiddenFromC
fun hiddenFunction(): Int = 1

@HiddenFromC
var hiddenProperty: Int = 2

@HiddenFromC
class HiddenClass {
    fun value(): Int = 3
    class Nested
}

@HiddenFromC
object HiddenObject {
    fun value(): Int = 4
}

@CInternal
fun hiddenByMetaAnnotation(): Int = 5

@CInternal
val propertyHiddenByMetaAnnotation: Int = 6

@CInternal
class ClassHiddenByMetaAnnotation {
    fun value(): Int = 7
}

@HiddenFromC
@CName("hidden_from_c_explicit")
fun hiddenWithCName(): Int = 8

enum class Choice {
    VISIBLE,
    @HiddenFromC
    HIDDEN,
}

class Visible {
    @HiddenFromC
    var hiddenMemberProperty: Int = 9

    @HiddenFromC
    fun hiddenMember(): Int = 10

    fun value(): Int = hiddenMemberProperty + hiddenMember()
}

fun visibleFunction(): Int = hiddenFunction() + hiddenProperty + HiddenClass().value() +
        HiddenObject.value() + hiddenByMetaAnnotation() + propertyHiddenByMetaAnnotation +
        ClassHiddenByMetaAnnotation().value() + hiddenWithCName() + Visible().value()

@kotlin.native.HiddenFromObjC
fun visibleInC(): Int = 100

var visibleProperty: Int = 42

// MODULE: main(lib)
// FILE: main.kt
package hiddenfromc.consumer

fun useHiddenDeclarations(): Int = hiddenfromc.hiddenFunction() + hiddenfromc.hiddenProperty +
        hiddenfromc.HiddenClass().value() + hiddenfromc.HiddenObject.value() +
        hiddenfromc.hiddenByMetaAnnotation() + hiddenfromc.ClassHiddenByMetaAnnotation().value()
