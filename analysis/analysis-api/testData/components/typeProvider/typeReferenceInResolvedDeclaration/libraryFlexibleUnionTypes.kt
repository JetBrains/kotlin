// IGNORE_STANDALONE
// Standalone mode doesn't provide PSI for declarations from binary libraries
// LANGUAGE: +RichErrors
// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: lib/JavaClass.java
package lib;

public final class JavaClass {
    public static <T> T id(T t) {
        return t;
    }

    public static <T> java.util.List<T> list(T t) {
        return null;
    }
}

// FILE: lib.kt
package lib

error class Foo

@Target(AnnotationTarget.TYPE)
annotation class Ann

class Flexible {
    fun flexibleUnion(x: String | Foo) = JavaClass.id(x)

    fun flexibleUnionArgument(x: String | Foo) = JavaClass.list(x)

    fun <T> flexibleTypeParameterUnion(x: T | Foo) = JavaClass.id(x)

    fun annotatedFlexible(x: @Ann String) = JavaClass.id(x)

    fun annotatedFlexibleArgument(x: @Ann String) = JavaClass.list(x)

    fun annotatedFlexibleUnion(x: @Ann String | Foo) = JavaClass.id(x)

    fun extensionFunctionFlexibleUnion(x: (String.() -> Unit) | Foo) = JavaClass.id(x)

    fun innerFlexible(x: Outer<String>.Inner<Int>) = JavaClass.id(x)

    fun innerFlexibleUnion(x: Outer<String>.Inner<Int> | Foo) = JavaClass.id(x)
}

class Outer<A> {
    inner class Inner<B>
}

// MODULE: main(lib)
// FILE: main.kt
import lib.Flexible

fun test(flexible: Flex<caret>ible) {}
