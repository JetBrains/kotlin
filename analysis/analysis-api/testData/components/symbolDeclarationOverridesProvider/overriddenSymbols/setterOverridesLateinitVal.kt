// LANGUAGE: +LateinitVals
open class Base {
    open lateinit val foo: String
}

class Derived : Base() {
    override var foo: String = ""
        s<caret>et(value) {}
}
