// LANGUAGE: +LateinitVals
annotation class Anno

open class Base {
    open lateinit val foo: String
}

class Derived : Base() {
    override lateinit val foo: String
        @Anno s<caret>et
}
