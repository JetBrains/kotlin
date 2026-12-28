// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +WhenGuards
// LANGUAGE_FEATURE_TOGGLED: SmartCastsFromAdjacentWhenConditions
// DUMP_CFG: FLOW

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

fun result(a: Animal) = when (a) {
    is Animal.Cat if a.name == null -> 0
    is Animal.Cat if a.name<!UNSAFE_CALL!>.<!>length < 3 -> a.name<!UNSAFE_CALL!>.<!>length
    else -> -1
}

fun direct(a: Animal.Cat) = when {
    a.name == null -> "unknown"
    a.name.length < 3 -> "short"
    else -> "other"
}

fun nested(a: Animal) = if (a is Animal.Cat) {
    if (a.name == null) "unknown" else if (a.name.length < 3) "short" else "other"
} else "dog"

fun explicitCheck(a: Animal) = when {
    a is Animal.Cat && a.name == null -> "unknown"
    a is Animal.Cat && (a.name != null && a.name.length < 3) -> "short"
    else -> "other"
}

fun literalTrueResult(a: Animal) = when {
    a is Animal.Cat && a.name == null -> 0
    a is Animal.Cat && true -> a.name<!UNSAFE_CALL!>.<!>length
    else -> -1
}

fun guardedLiteralTrueResult(a: Animal) = when (a) {
    is Animal.Cat if a.name == null -> 0
    is Animal.Cat if true -> a.name<!UNSAFE_CALL!>.<!>length
    else -> -1
}

// FILE: Animal.kt
sealed interface Animal {
    data object Dog : Animal
    data class Cat(val name: String? = null) : Animal
}

/* GENERATED_FIR_TAGS: andExpression, classDeclaration, comparisonExpression, equalityExpression, functionDeclaration,
guardCondition, ifExpression, integerLiteral, interfaceDeclaration, isExpression, nestedClass, nullableType,
objectDeclaration, primaryConstructor, propertyDeclaration, sealed, smartcast, stringLiteral, whenExpression,
whenWithSubject */
