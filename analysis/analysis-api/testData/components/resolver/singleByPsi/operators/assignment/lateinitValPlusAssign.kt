// LANGUAGE: +LateinitVals
class Box {
    operator fun plusAssign(item: String) {}
}

class Foo {
    lateinit val box: Box
}

fun usage(foo: Foo) {
    foo.box +<caret>= "item"
}
