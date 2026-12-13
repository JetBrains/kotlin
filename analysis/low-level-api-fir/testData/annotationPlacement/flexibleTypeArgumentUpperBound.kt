@Target(AnnotationTarget.TYPE)
annotation class A

class Box<T>

fun test(lower: <expr>Box<String></expr>, upper: <expr_upper>Box<@A String?></expr_upper>) {}
