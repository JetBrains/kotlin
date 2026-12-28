// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +WhenGuards
// LANGUAGE_FEATURE_TOGGLED: SmartCastsFromAdjacentWhenConditions

sealed interface Animal {
    data class Cat(val name: String?) : Animal
    data object Dog : Animal
}
fun exact(a: Animal, flag: Boolean) = when {
    a is Animal.Cat && a.name == null && flag -> "skip"
    a is Animal.Cat && a.name<!UNSAFE_CALL!>.<!>length < 3 -> "short"
    else -> "other"
}
fun exactGuard(a: Animal, flag: Boolean) = when (a) {
    is Animal.Cat if a.name == null && flag -> "skip"
    is Animal.Cat if a.name<!UNSAFE_CALL!>.<!>length < 3 -> "short"
    else -> "other"
}

/* GENERATED_FIR_TAGS: andExpression, classDeclaration, comparisonExpression, equalityExpression, functionDeclaration,
guardCondition, integerLiteral, interfaceDeclaration, isExpression, nestedClass, nullableType, objectDeclaration,
primaryConstructor, propertyDeclaration, sealed, smartcast, stringLiteral, whenExpression, whenWithSubject */
