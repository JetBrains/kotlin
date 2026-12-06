open class Foo {
    private fun foo() {}

    fun test(obj: Foo?) {
        if (obj is Bar) {
            // The compiler replaces the smart cast of the receiver with one to `Foo`, where `foo` is visible
            <expr>obj</expr>.foo()
        }
    }
}

class Bar : Foo()
