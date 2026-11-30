// LANGUAGE: +CompanionBlocks +CompanionExtensions +ImprovedTypeParameterCapturing
open class A<T> {
    inner class AInner
    class ANested
}

class Outer<T> : A<T>() {
    inner class Inner
}

companion fun Outer.f() {
    <expr>Inner::class</expr>
}
