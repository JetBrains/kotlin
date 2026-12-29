// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +WhenGuards
// LANGUAGE_FEATURE_TOGGLED: SmartCastsFromAdjacentWhenConditions

// MODULE: lib
// FILE: Animal.kt
sealed interface Animal {
    data object Dog : Animal
    data class Cat(val name: String? = null) : Animal
}

// MODULE: main(lib)
// FILE: Use.kt
fun guarded(a: Animal) = when (a) {
    is Animal.Dog -> "dog"
    is Animal.Cat if a.name == null -> "unknown"
    is Animal.Cat if a.name<!UNSAFE_CALL!>.<!>length < 3 -> "short"
    else -> "other"
}

fun subjectless(a: Animal) = when {
    a is Animal.Cat && a.name == null -> "unknown"
    a is Animal.Cat && a.name<!UNSAFE_CALL!>.<!>length < 3 -> "short"
    else -> "other"
}

fun pick(value: Any?): Boolean = true
fun pick(value: String): Int = 0

// An incorrect smart cast of the foreign property would select the non-Boolean overload.
fun selectedOverload(a: Animal) = when {
    a is Animal.Cat && a.name == null -> 0
    a is Animal.Cat && pick(a.name) -> 1
    else -> 2
}

/* GENERATED_FIR_TAGS: andExpression, classDeclaration, comparisonExpression, equalityExpression, functionDeclaration,
guardCondition, integerLiteral, interfaceDeclaration, isExpression, nestedClass, nullableType, objectDeclaration,
primaryConstructor, propertyDeclaration, sealed, smartcast, stringLiteral, whenExpression, whenWithSubject */
