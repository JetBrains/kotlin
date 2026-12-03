// LANGUAGE: +RichErrors
// IGNORE_SYMBOL_LIGHT_CLASSES: KT-89111
// LIBRARY_PLATFORMS: JVM
package test

error class Foo

open class Base

class UnionTypesAmbiguousOverloads {
    fun <T : Comparable<T>> unionAndClassBound(t: T) {}

    // The union is the class bound of the JVM signature, which drops `Base`
    fun <T> unionAndClassBound(t: T) where T : Base | Foo, T : Base {}

    // The overloads have the same erased parameters and differ only in the return type
    fun returnType(p: String | Foo): Int = 0

    fun returnType(p: Any): String = ""

    // The components of reference arrays aren't compared
    @JvmName("arrayParameter")
    fun unionAndStringArray(p: String | Foo, a: Array<String>) {}

    @JvmName("arrayParameter")
    fun anyAndNumberArray(p: Any, a: Array<Number>) {}
}

// DECLARATIONS_NO_LIGHT_ELEMENTS: UnionTypesAmbiguousOverloads.class[returnType;unionAndClassBound;unionAndStringArray]
