// LANGUAGE: +InlineClasses

inline value class Foo(val l: Long) {
    fun empty() {}
    fun param(x: Double) {}
    fun Any.extension(y: String) {}
}