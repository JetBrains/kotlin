// LANGUAGE: +InlineClasses

interface A<T> {
    fun foo(a: T)
}

inline value class Foo(val x: Long) : A<Foo> {
    override fun foo(a: Foo) {}
}