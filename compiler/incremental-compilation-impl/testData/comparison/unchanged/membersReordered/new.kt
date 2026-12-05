package test

fun topLevelBar(): Int = 0
fun topLevelFoo(x: String): String = x
fun topLevelFoo(x: Int) {}
fun topLevelFoo() {}

var topLevelSecond = "2"
val topLevelFirst = 1

typealias SecondAlias = String
typealias FirstAlias = Int

class ClassWithReorderedMembers(val a: Int) {
    inner class Inner
    class Nested

    private fun baz() {}
    fun bar(): Int = 0
    fun foo(x: String): String = x
    fun foo(x: Int) {}
    fun foo() {}

    private val third = 3.0
    var second = "2"
    val first = 1

    constructor(a: Int, b: Int) : this(a + b)
    constructor(s: String) : this(s.length)
}
