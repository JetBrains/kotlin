// LANGUAGE: +InlineClasses

interface A<T> {
    fun foo(): T
}

inline value class Foo(val x: Long) : A<Foo> {
    override fun foo() = this
}