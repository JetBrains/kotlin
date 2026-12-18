// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB

class Cart {
    fun addItem(name: String) {}
}

fun test(cart: Cart) {
    println(cart.<!UNRESOLVED_REFERENCE, WHAT_TO_DO!>addItems<!>("tea"))
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, stringLiteral */
