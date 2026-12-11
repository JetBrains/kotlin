package test

class ClassWithReorderedMembers(val a: Int) {
    constructor(s: String) : this(s.length)
    constructor(a: Int, b: Int) : this(a + b)

    val first = 1
    var second = "2"
    private val third = 3.0

    fun foo() {}
    fun foo(x: Int) {}
    fun foo(x: String): String = x
    fun bar(): Int = 0
    private fun baz() {}

    class Nested
    inner class Inner
}

typealias FirstAlias = Int
typealias SecondAlias = String

val topLevelFirst = 1
var topLevelSecond = "2"

fun topLevelFoo() {}
fun topLevelFoo(x: Int) {}
fun topLevelFoo(x: String): String = x
fun topLevelBar(): Int = 0
