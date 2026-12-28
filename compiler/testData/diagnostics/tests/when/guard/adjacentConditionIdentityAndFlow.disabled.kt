// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +WhenGuards
// LANGUAGE_FEATURE_TOGGLED: SmartCastsFromAdjacentWhenConditions
// WITH_STDLIB

sealed interface Animal {
    data class Cat(val name: String?, val other: String? = null) : Animal
    data class Dog(val name: String?) : Animal
    class Custom : Animal {
        private var reads = 0
        val name: String? get() = if (reads++ == 0) "first" else null
    }
    class Mutable(var name: String?) : Animal
    interface Named {
        val name: String?
    }
    class Forwarded(named: Named) : Animal, Named by named
    class Delegated(stored: String?) : Animal {
        val name: String? by lazy { stored }
    }
}

// If the repeated type check succeeds, the failed != null check implies a null value.
fun flipped(a: Animal) = when {
    a is Animal.Cat && a.name != null -> 0
    a is Animal.Cat && a.name<!UNSAFE_CALL!>.<!>length < 3 -> 1
    else -> 2
}

fun differentParameter(a: Animal, b: Animal) = when {
    a is Animal.Cat && a.name == null -> 0
    b is Animal.Cat && b.name<!UNSAFE_CALL!>.<!>length < 3 -> 1
    else -> 2
}

fun differentMember(a: Animal) = when (a) {
    is Animal.Cat if a.name == null -> 0
    is Animal.Cat if a.other<!UNSAFE_CALL!>.<!>length < 3 -> 1
    else -> 2
}

fun differentType(a: Animal) = when {
    a is Animal.Cat && a.name == null -> 0
    a is Animal.Dog && a.name<!UNSAFE_CALL!>.<!>length < 3 -> 1
    else -> 2
}

fun customGetter(a: Animal) = when (a) {
    is Animal.Custom if a.name == null -> 0
    is Animal.Custom if a.name<!UNSAFE_CALL!>.<!>length < 3 -> 1
    else -> 2
}

fun mutableMember(a: Animal) = when {
    a is Animal.Mutable && a.name == null -> 0
    a is Animal.Mutable && a.name<!UNSAFE_CALL!>.<!>length < 3 -> 1
    else -> 2
}

fun delegatedMember(a: Animal) = when {
    a is Animal.Delegated && a.name == null -> 0
    a is Animal.Delegated && a.name<!UNSAFE_CALL!>.<!>length < 3 -> 1
    else -> 2
}

fun forwardedMember(a: Animal) = when {
    a is Animal.Forwarded && a.name == null -> 0
    a is Animal.Forwarded && a.name<!UNSAFE_CALL!>.<!>length < 3 -> 1
    else -> 2
}

fun literalFalse(a: Animal) = when {
    a is Animal.Cat && false -> 0
    a is Animal.Cat && a.name<!UNSAFE_CALL!>.<!>length < 3 -> 1
    else -> 2
}

fun literalFalseAfterJoin(a: Animal) {
    when {
        a is Animal.Cat && a.name == null -> Unit
        a is Animal.Cat && false -> Unit
        else -> Unit
    }
    if (a is Animal.Cat) a.name<!UNSAFE_CALL!>.<!>length
}

fun changedAlias(input: Animal) {
    var a = input
    when {
        a is Animal.Cat && a.name == null -> Unit
        a is Animal.Cat && run {
            a = Animal.Cat(null)
            (a <!USELESS_CAST!>as Animal.Cat<!>).name<!UNSAFE_CALL!>.<!>length < 3
        } -> Unit
        else -> Unit
    }
}

fun mutableReceiver(input: Animal) {
    var a = input
    when {
        a is Animal.Cat && a.name == null -> Unit
        a is Animal.Cat && a.name<!UNSAFE_CALL!>.<!>length < 3 -> Unit
        else -> Unit
    }
    a = Animal.Cat(null)
}

fun interveningBranch(a: Animal, flag: Boolean) = when {
    a is Animal.Cat && a.name == null -> 0
    flag -> 1
    a is Animal.Cat && a.name<!UNSAFE_CALL!>.<!>length < 3 -> 2
    else -> 3
}

fun nullableTest(a: Animal?) = when {
    a is Animal.Cat? && a?.name == null -> 0
    a is Animal.Cat && a.name<!UNSAFE_CALL!>.<!>length < 3 -> 1
    else -> 2
}

fun nestedOr(a: Animal, flag: Boolean) = when {
    (a is Animal.Cat && a.name == null) || flag -> 0
    a is Animal.Cat && a.name<!UNSAFE_CALL!>.<!>length < 3 -> 1
    else -> 2
}

fun falseFlow(a: Animal) = when {
    a is Animal.Cat && a.name == null -> 0
    a is Animal.Cat && (a.name<!UNSAFE_CALL!>.<!>length < 3 && a.other != null) -> 1
    a is Animal.Cat && a.other<!UNSAFE_CALL!>.<!>length < 3 -> 2
    else -> 3
}

fun afterJoin(a: Animal) {
    when {
        a is Animal.Cat && a.name == null -> Unit
        a is Animal.Cat && a.name<!UNSAFE_CALL!>.<!>length < 3 -> Unit
        else -> Unit
    }
    if (a is Animal.Cat) a.name<!UNSAFE_CALL!>.<!>length
}

// An explicit local alias is outside the supported shape even if immutable.
fun localAlias(a: Animal): Int {
    val b = a
    return when {
        b is Animal.Cat && b.name == null -> 0
        b is Animal.Cat && b.name<!UNSAFE_CALL!>.<!>length < 3 -> 1
        else -> 2
    }
}

fun finallyPath(a: Animal, flag: Boolean): Int {
    try {
        if (flag) return 0
        return 1
    } finally {
        when {
            a is Animal.Cat && a.name == null -> Unit
            a is Animal.Cat && a.name<!UNSAFE_CALL!>.<!>length < 3 -> Unit
            else -> Unit
        }
    }
}

fun aliasReassignedInRhs(a: Animal) {
    var alias = a
    when {
        a is Animal.Cat && a.name == null -> Unit
        a is Animal.Cat && run {
            if (<!USELESS_IS_CHECK!>alias is Animal.Cat<!>) alias.name<!UNSAFE_CALL!>.<!>length
            alias = Animal.Cat(null)
            alias.name<!UNSAFE_CALL!>.<!>length < 3
        } -> Unit
        else -> Unit
    }
}

fun guardedMutableReceiver(input: Animal) {
    var a = input
    val change = { a = Animal.Cat(null) }
    when (a) {
        is Animal.Cat if a.<!UNRESOLVED_REFERENCE!>name<!> == null -> Unit
        is Animal.Cat if a.<!UNRESOLVED_REFERENCE!>name<!>.length < 3 -> Unit
        else -> Unit
    }
    change()
}

fun loop(input: Animal) {
    var a = input
    repeat(2) {
        when {
            a is Animal.Cat && a.name == null -> Unit
            a is Animal.Cat && a.name<!UNSAFE_CALL!>.<!>length < 3 -> Unit
            else -> Unit
        }
        a = Animal.Cat(null)
    }
}

/* GENERATED_FIR_TAGS: andExpression, asExpression, assignment, classDeclaration, comparisonExpression,
disjunctionExpression, equalityExpression, functionDeclaration, getter, guardCondition, ifExpression,
incrementDecrementExpression, inheritanceDelegation, integerLiteral, interfaceDeclaration, isExpression, lambdaLiteral,
localProperty, nestedClass, nullableType, primaryConstructor, propertyDeclaration, propertyDelegate, safeCall, sealed,
smartcast, stringLiteral, tryExpression, whenExpression, whenWithSubject */
