// LANGUAGE: +InlineClasses

inline value class Foo(val x: Int) {
    val prop: Int get() = 1
    val asThis: Foo get() = this
}