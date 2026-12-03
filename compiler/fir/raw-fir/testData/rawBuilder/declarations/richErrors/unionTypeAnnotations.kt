error class Foo

@Target(AnnotationTarget.TYPE)
annotation class Anno(val position: String)

fun foo(
    a: @Anno("primary") String | Foo,
    b: @Anno("union") (String | Foo),
    c: @Anno("union") (@Anno("primary") String | @Anno("error") Foo),
): @Anno("return") (String | Foo) = ""
