// LANGUAGE: +RichErrors
// IGNORE_SYMBOL_LIGHT_CLASSES: KT-89111
package test

error class Foo

error class Bar

typealias Errs = Foo | Bar

open class Base

class UnionTypes {
    fun parameter(p: Int) {}

    fun parameter(p: String | Foo) {}

    fun aliasParameter(p: Int) {}

    fun aliasParameter(p: Errs) {}

    fun <T : Comparable<T>> bound(t: T) {}

    fun <T : CharSequence | Foo> bound(t: T) {}

    fun <T : CharSequence> boundWithInterface(t: T) {}

    fun <T> boundWithInterface(t: T) where T : Comparable<T>, T : String | Foo {}

    fun <T : Comparable<T>> classAndUnionBound(t: T) {}

    fun <T> classAndUnionBound(t: T) where T : Base, T : Base | Foo {}

    fun <T : Comparable<T>> unionAndClassBound(t: T) {}

    fun <T> unionAndClassBound(t: T) where T : Base | Foo, T : Base {}

    fun <T> unionBoundAndReturnType(t: T): Int where T : Base | Foo, T : Base = 0

    fun <T> unionBoundAndReturnType(t: T): String = ""

    fun <T> unionBoundAndNullableReturnType(t: T): Int where T : Base | Foo, T : Base = 0

    fun <T> unionBoundAndNullableReturnType(t: T): Int? = null

    fun returnType(): String | Foo = ""
}

// DECLARATIONS_NO_LIGHT_ELEMENTS: UnionTypes.class[aliasParameter;bound;boundWithInterface;classAndUnionBound;parameter;unionAndClassBound;unionBoundAndNullableReturnType;unionBoundAndReturnType], UnionTypesKt.class[Errs]
