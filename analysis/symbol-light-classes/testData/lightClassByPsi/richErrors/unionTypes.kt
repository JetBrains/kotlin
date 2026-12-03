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

    fun returnType(): String | Foo = ""
}

class UnionConstructor(p: Int) {
    constructor(p: String | Foo) : this(0)
}

// DECLARATIONS_NO_LIGHT_ELEMENTS: UnionConstructor.class[<init>], UnionTypes.class[aliasParameter;bound;boundWithInterface;classAndUnionBound;parameter], UnionTypesKt.class[Errs]
