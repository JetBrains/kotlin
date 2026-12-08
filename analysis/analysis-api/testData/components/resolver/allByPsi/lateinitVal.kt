// LANGUAGE: +LateinitVals
class Foo {
    lateinit val name: String

    fun member() {
        name = "member"
    }
}

lateinit val topLevel: String

fun usage(foo: Foo) {
    foo.name = "function"
    topLevel = foo.name
    Foo::name
    ::topLevel
}
