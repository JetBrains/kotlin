// IGNORE_STANDALONE
// KT-91917
// `LLStandaloneFirElementByPsiElementChooser` doesn't support union types
// LANGUAGE: +RichErrors
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtClass
// MAIN_FILE_NAME: Flexible
// RENDER_TYPE_REFERENCES
// FILE: Flexible.kt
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

// FILE: JavaClass.java
public final class JavaClass {
    public static <T> T id(T t) {
        return t;
    }

    public static <T> java.util.List<T> list(T t) {
        return null;
    }
}
