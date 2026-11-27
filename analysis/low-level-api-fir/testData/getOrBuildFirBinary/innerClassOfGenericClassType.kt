// IGNORE_STANDALONE
// KT-91917
// `LLStandaloneFirElementByPsiElementChooser` doesn't match types of inner classes of generic classes
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtNamedFunction

class Outer<T> {
    inner class Inner<S>

    fun functionWithInnerClassType(p: Outer<String>.Inner<Int>) {}
}
