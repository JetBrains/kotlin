// LANGUAGE: +RichErrors
// LIBRARY_PLATFORMS: JVM
// WITH_STDLIB
// FILE: unionTypeBeans.kt
import kotlin.contracts.*

error class Foo

typealias L<T> = List<T>

class Abbreviations {
    fun suspendInAliasArgument(l: L<suspend () -> Unit>) {}

    fun suspendUnionInAliasArgument(l: L<(suspend () -> Unit) | Foo>) {}
}

class Flexible {
    fun flexibleUnion(x: String | Foo) = JavaClass.id(x)

    fun flexibleUnionArgument(x: String | Foo) = JavaClass.list(x)

    fun <T> flexibleTypeParameterUnion(x: T | Foo) = JavaClass.id(x)
}

@OptIn(ExperimentalContracts::class)
fun isUnion(x: Any?): Boolean {
    contract { returns(true) implies (x is (String | Foo)) }
    return x != null
}

@OptIn(ExperimentalContracts::class)
fun isUnionArgument(x: Any?): Boolean {
    contract { returns(true) implies (x is List<String | Foo>) }
    return x != null
}

// FILE: JavaClass.java
public final class JavaClass {
    public static <T> T id(T t) {
        return t;
    }

    public static <T> java.util.List<T> list(T t) {
        return null;
    }
}
