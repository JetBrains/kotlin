// LANGUAGE: +LateinitVals
package pack

open class Base {
    open lateinit val bar: String
}

class Impl : Base() {
    override var b<caret>ar: String = ""
}
