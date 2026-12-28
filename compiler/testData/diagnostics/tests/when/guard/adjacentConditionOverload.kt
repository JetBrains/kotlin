// RUN_PIPELINE_TILL: CODEGEN
// LANGUAGE_FEATURE_TOGGLED: SmartCastsFromAdjacentWhenConditions

sealed interface Animal {
    data object Dog : Animal
    data class Cat(val name: String? = null) : Animal
}

fun pick(value: Any?): Boolean = true
fun pick(value: String): Boolean = false

// For Animal.Cat("x"), selectedOverload returns 1 when disabled and 2 when enabled.
fun selectedOverload(a: Animal) = when {
    a is Animal.Cat && a.name == null -> 0
    a is Animal.Cat && pick(a.name) -> 1
    else -> 2
}

/* GENERATED_FIR_TAGS: andExpression, classDeclaration, equalityExpression, functionDeclaration, integerLiteral,
interfaceDeclaration, isExpression, nestedClass, nullableType, objectDeclaration, primaryConstructor,
propertyDeclaration, sealed, smartcast, whenExpression */
