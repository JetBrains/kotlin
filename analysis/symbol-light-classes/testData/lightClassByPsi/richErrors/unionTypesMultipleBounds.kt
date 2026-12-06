// LANGUAGE: +RichErrors
package test

error class Foo

open class Base

class UnionTypes {
    fun <T> boundWithInterface(t: T) where T : Comparable<T>, T : String | Foo {}

    fun <T> classAndUnionBound(t: T) where T : Base, T : Base | Foo {}

}

// COMPILATION_ERRORS
