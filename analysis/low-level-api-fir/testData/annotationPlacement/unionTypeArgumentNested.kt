// LANGUAGE: +RichErrors
@Target(AnnotationTarget.TYPE)
annotation class A

error class E
class Box<T>

fun test(a: <expr>Box<List<@A String> | E></expr>) {}
