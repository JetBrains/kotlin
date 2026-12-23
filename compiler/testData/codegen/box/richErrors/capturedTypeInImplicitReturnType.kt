// LANGUAGE: +RichErrors
// WITH_STDLIB
// ISSUE: KT-93091
// IGNORE_BACKEND: ANY
// ^ KT-93091: captured types are not approximated in union types

error object MyError

class B<E : RichError>(val value: Int | E) {
    fun foo(): Int | E = value
    fun list(): List<Int | E> = listOf<Int | E>(value)
    fun function(): (Int | E) -> Int | E = { it }
}

class C<T>(val value: T) {
    fun foo(): T | MyError = value
}

fun star(x: B<*>) = x.foo()
fun out(x: B<out MyError>) = x.foo()
fun `in`(x: B<in MyError>) = x.foo()
fun list(x: B<*>) = x.list()
fun function(x: B<*>) = x.function()
fun nonErrorComponent(x: C<*>) = x.foo()
val B<*>.property get() = foo()

class Member(val x: B<*>) {
    val property = x.foo()
    fun function() = x.foo()
}

fun box(): String {
    val b = B<MyError>(5)
    if (star(b) != 5) return "Fail star"
    if (out(b) != 5) return "Fail out"
    if (`in`(b) != 5) return "Fail in"
    if (list(b) != listOf(5)) return "Fail list"
    function(b)
    if (nonErrorComponent(C("a")) != "a") return "Fail nonErrorComponent"
    if (b.property != 5) return "Fail property"
    if (Member(b).property != 5) return "Fail member property"
    if (Member(b).function() != 5) return "Fail member function"
    if (star(B<MyError>(MyError)) != MyError) return "Fail error"
    return "OK"
}
