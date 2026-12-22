// LANGUAGE: +RichErrors
// WITH_STDLIB

fun foo(x: Int | RichError) {}
fun bar(x: List<Int | RichError>) {}
inline fun inlineBar(x: List<Int | RichError>) {}

class ClassWithUnion<T: Any | RichError> {
    var propWithUnion: Int | RichError = 42
    var propReferencesUnion: List<T> = emptyList()
    internal var internalVarWithReference: List<T> = emptyList()

    @get:JvmName("getterCustomJvmName")
    @set:JvmName("setterCustomJvmName")
    internal var internalVarWithReferenceAndJvmName: List<T> = emptyList()

    fun foo() {}
    fun <U: T> bar() {}
}
