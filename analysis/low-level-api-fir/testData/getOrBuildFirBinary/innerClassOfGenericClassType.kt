// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtNamedFunction

class Outer<T> {
    inner class Inner<S>

    fun functionWithInnerClassType(p: Outer<String>.Inner<Int>) {}
}
