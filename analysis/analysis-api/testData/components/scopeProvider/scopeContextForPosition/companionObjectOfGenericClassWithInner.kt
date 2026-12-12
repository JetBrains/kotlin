// LANGUAGE: +ImprovedTypeParameterCapturing
open class A<T> {
    inner class AInner
    class ANested
}

class Outer<T> : A<T>() {
    inner class Inner

    companion object {
        fun f() {
            <expr>Inner::class</expr>
        }
    }
}
