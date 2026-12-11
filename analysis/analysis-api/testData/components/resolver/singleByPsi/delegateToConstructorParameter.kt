fun f(x: Int) {
    class A(x: String) {
        val y by lazy { <expr>x</expr> }
    }
}

// LOOK_UP_FOR_ELEMENT_OF_TYPE: KtNameReferenceExpression
