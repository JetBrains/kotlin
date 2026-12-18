// RUN_PIPELINE_TILL: FRONTEND

class Cart {
    fun addItem(name: String, quantity: Int) {}
    fun removeItem(name: String) {}
    val total: Int get() = 0
}

fun test(cart: Cart) {
    cart.<!UNRESOLVED_REFERENCE, WHAT_TO_DO!>addItems<!>("tea", 2)
    cart.<!UNRESOLVED_REFERENCE, WHAT_TO_DO!>totl<!>
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, getter, integerLiteral, propertyDeclaration, stringLiteral */
