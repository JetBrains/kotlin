// RUN_PIPELINE_TILL: CODEGEN
// WITH_STDLIB

class Cart {
    fun addItem(name: String) {}
}

fun test(cart: Cart) {
    cart.addItem("tea")
    println(listOf(1).first())
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, integerLiteral, stringLiteral */
