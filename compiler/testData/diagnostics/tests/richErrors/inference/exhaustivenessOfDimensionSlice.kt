// RUN_PIPELINE_TILL: FRONTEND
enum class Color { RED, GREEN }

sealed interface Shape
class Circle : Shape
class Square : Shape

error class E1
error class E2

fun <T> withoutE1(x: T | E1): T = null!!

fun <HA : Color | E1> enumBound(h: HA): Int {
    val x = withoutE1(h)
    val a = <!NO_ELSE_IN_WHEN!>when<!> (x) {
        Color.RED -> 1
        Color.GREEN -> 2
    }
    val b = <!NO_ELSE_IN_WHEN!>when<!> (x) {
        Color.RED -> 1
    }
    return a + b
}

fun <HB : Shape | E1> sealedBound(h: HB): Int {
    val x = withoutE1(h)
    val a = <!NO_ELSE_IN_WHEN!>when<!> (x) {
        is Circle -> 1
        is Square -> 2
    }
    val b = <!NO_ELSE_IN_WHEN!>when<!> (x) {
        is Circle -> 1
    }
    return a + b
}

fun <HC : Shape | E1> smartCastToNonError(h: HC): Int {
    if (h is NonError) {
        val a = <!NO_ELSE_IN_WHEN!>when<!> (h) {
            is Circle -> 1
            is Square -> 2
        }
        val b = <!NO_ELSE_IN_WHEN!>when<!> (h) {
            is Square -> 2
        }
        return a + b
    }
    return 0
}

fun <HD : Color? | E1> nullableBound(h: HD): Int {
    val x = withoutE1(h)
    val a = <!NO_ELSE_IN_WHEN!>when<!> (x) {
        Color.RED -> 1
        Color.GREEN -> 2
        <!SENSELESS_NULL_IN_WHEN!>null<!> -> 3
    }
    val b = <!NO_ELSE_IN_WHEN!>when<!> (x) {
        Color.RED -> 1
        Color.GREEN -> 2
    }
    return a + b
}

fun <HE : Color | E1 | E2> richErrorSlice(h: HE): Int {
    if (h is RichError) {
        val a = <!NO_ELSE_IN_WHEN!>when<!> (h) {
            is E1 -> 1
            is E2 -> 2
        }
        val b = <!NO_ELSE_IN_WHEN!>when<!> (h) {
            is E1 -> 1
        }
        return a + b
    }
    return 0
}

/* GENERATED_FIR_TAGS: additiveExpression, checkNotNullCall, classDeclaration, dnnType, enumDeclaration, enumEntry,
equalityExpression, functionDeclaration, ifExpression, integerLiteral, interfaceDeclaration, intersectionType,
isExpression, localProperty, nullableType, propertyDeclaration, sealed, smartcast, typeConstraint, typeParameter,
whenExpression, whenWithSubject */
