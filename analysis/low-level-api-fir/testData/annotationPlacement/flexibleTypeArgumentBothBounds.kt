@Target(AnnotationTarget.TYPE)
annotation class A

@Target(AnnotationTarget.TYPE)
annotation class B

class Box<T>

fun test(lower: <expr>Box<@A String></expr>, upper: <expr_upper>Box<@B String?></expr_upper>) {}
