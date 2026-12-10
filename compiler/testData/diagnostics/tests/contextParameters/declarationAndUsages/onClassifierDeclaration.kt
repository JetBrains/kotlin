// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +ContextParameters
// WITH_STDLIB

class A

<!SYNTAX!>context(c: A)<!>
class Test1

<!SYNTAX!>context(c: A)<!>
object Test2

<!SYNTAX!>context(c: A)<!>
interface Test3

<!SYNTAX!>context(c: A)<!>
fun interface Test4 {
    fun foo()
}

<!SYNTAX!>context(c: A)<!>
data class Test5(val a: Int)

<!SYNTAX!>context(c: A)<!>
data object Test6 {}

<!SYNTAX!>context(c: A)<!>
enum class Test7 {
    <!UNSUPPORTED!>context(c: A)<!>
    FIRST
}

<!SYNTAX!>context(c: A)<!>
@JvmInline
value class Test8(val a: Int)

<!SYNTAX!>context(c: A)<!>
annotation class Test9

<!SYNTAX!>context(c: A)<!>
class Test10<T>

class Test11 {
    <!SYNTAX!>context(c: A)<!>
    class Nested

    <!SYNTAX!>context(c: A)<!>
    inner class Inner

    <!SYNTAX!>context(c: A)<!>
    object Obj

    <!SYNTAX!>context(c: A)<!>
    companion object { }
}

val test12 = context(<!UNRESOLVED_REFERENCE!>c<!><!SYNTAX!>: A<!>)<!SYNTAX!><!> object<!SYNTAX!><!> { }

<!UNSUPPORTED!>context(c: A)<!>
typealias Test13 = String

<!SYNTAX!>context(c: A)<!> <!SYNTAX!>context(d: A)<!>
class Test14

<!SYNTAX!>context(A)<!>
class Test15

<!SYNTAX!>context(c: A)<!>
enum<!SYNTAX!><!> Test20 { ENTRY }

fun local() {
    <!SYNTAX!>context(c: A)<!>
    class Test16

    <!SYNTAX!>context(c: A)<!>
    object Test17

    <!SYNTAX!>context(c: A)<!>
    interface Test18
}

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, enumDeclaration, enumEntry, functionDeclaration,
interfaceDeclaration, localClass, nestedClass, nullableType, objectDeclaration, primaryConstructor, propertyDeclaration,
typeAliasDeclaration, typeParameter */
