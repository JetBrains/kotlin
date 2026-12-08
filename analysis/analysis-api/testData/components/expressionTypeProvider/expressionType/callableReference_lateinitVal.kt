// LANGUAGE: +LateinitVals
class Foo {
    lateinit val name: String
}

fun usage() {
    <expr>Foo::name</expr>
}
