// LANGUAGE: +RichErrors
// LIBRARY_PLATFORMS: JVM
// WITH_STDLIB
// FILE: unionTypeBeans.kt
import kotlin.contracts.*

error class Foo

typealias L<T> = List<T>

@Target(AnnotationTarget.TYPE)
annotation class Ann

enum class Level { LOW, HIGH }

@Target(AnnotationTarget.TYPE)
annotation class AnnWithArguments(val name: String, val count: Int, val level: Level)

annotation class Nested(val count: Int)

@Target(AnnotationTarget.TYPE)
annotation class AnnWithNested(val nested: Nested)

class Abbreviations {
    fun suspendInAliasArgument(l: L<suspend () -> Unit>) {}

    fun suspendUnionInAliasArgument(l: L<(suspend () -> Unit) | Foo>) {}

    fun annotatedInAliasArgument(l: L<@Ann String>) {}

    fun annotatedUnionInAliasArgument(l: L<@Ann (String | Foo)>) {}

    fun annotationWithArgumentsInAliasArgument(l: L<@AnnWithArguments("name", 1, Level.HIGH) String>) {}

    fun extensionInAliasArgument(l: L<String.() -> Unit>) {}

    fun namedParameterInAliasArgument(l: L<(name: String) -> Unit>) {}

    fun nestedAnnotationInAliasArgument(l: L<@AnnWithNested(Nested(1)) String>) {}
}

class Flexible {
    fun flexibleUnion(x: String | Foo) = JavaClass.id(x)

    fun flexibleUnionArgument(x: String | Foo) = JavaClass.list(x)

    fun <T> flexibleTypeParameterUnion(x: T | Foo) = JavaClass.id(x)

    fun annotatedFlexibleArgument(x: @Ann String) = JavaClass.list(x)

    fun innerFlexible(x: Outer<String>.Inner<Int>) = JavaClass.id(x)

    fun innerFlexibleUnion(x: Outer<String>.Inner<Int> | Foo) = JavaClass.id(x)
}

class Outer<A> {
    inner class Inner<B>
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
