// COMPILATION_ERRORS

annotation class Anno

context(a: A)
class TopLevelClass

context(a: A) interface TopLevelInterface

context(a: A)
object TopLevelObject

context(A, b: B)
@Anno
private data class AnnotatedAfter(val x: Int)

@Anno
context(a: A)
enum class AnnotatedBefore { ENTRY }

context(a: A) annotation class AnnotationClass

context(a: A) fun interface FunInterface {
    fun foo()
}

context(a: A) context(b: B) class TwoLists

context()
class EmptyList

context(a: A, b: B
class UnclosedList

context(a: A
interface UnclosedListBeforeInterface

context(/* comment */ @Anno a: A, f: suspend () -> Unit)
class AnnotatedParameterAndComment

context(a: A) value class ValueClass(val x: Int)

context(a: A) enum WithoutClassKeyword { ENTRY }

class Outer {
    context(a: A)
    constructor()

    context(a: A)
    class Nested

    context(a: A)
    inner class Inner

    context(a: A)
    companion object
}

class PrimaryConstructor context(a: A) constructor()

fun local() {
    context(a: A)
    class LocalClass

    context(a: A)
    object LocalObject

    context(A)
    class LocalClassWithoutName
}
