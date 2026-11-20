// IGNORE_STANDALONE
// KT-91917
// `LLStandaloneFirElementByPsiElementChooser` doesn't support union types
// LANGUAGE: +RichErrors
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtClass
// MAIN_FILE_NAME: Flexible
// RENDER_TYPE_REFERENCES
// FILE: Flexible.kt
error class Foo

class Flexible {
    fun flexibleUnion(x: String | Foo) = JavaClass.id(x)

    fun flexibleUnionArgument(x: String | Foo) = JavaClass.list(x)

    fun <T> flexibleTypeParameterUnion(x: T | Foo) = JavaClass.id(x)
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
