// RUN_PIPELINE_TILL: FRONTEND
// CHECK_TYPE
// WITH_STDLIB


@kotlin.internal.<!INVISIBLE_REFERENCE, INVISIBLE_REFERENCE!>InlineOnly<!>
public inline fun <C, R> C.ifEmpty(f: () -> R): R where C : Collection<*>, C : R = if (isEmpty()) f() else this

@kotlin.jvm.JvmSynthetic
public inline fun <C, R> C.ifEmpty2(f: () -> R): R where C : Collection<*>, C : R = if (isEmpty()) f() else this

public inline fun <C, reified R> C.ifEmpty3(f: () -> R): R where C : Collection<*>, C : R = if (isEmpty()) f() else this

public fun <T> listOf(t: T): List<T> = TODO()


fun usage(c: List<String>) {
    val cn = c.ifEmpty { null }
    cn checkType { _<List<String>?>() }

    val cs = c.ifEmpty { listOf("x") }
    cs checkType { _<List<String>>() }
}

fun usage2(c: List<String>) {
    val cn = c.ifEmpty2 { null }
    cn checkType { _<List<String>?>() }

    val cs = c.ifEmpty2 { listOf("x") }
    cs checkType { _<List<String>>() }
}

fun usage3(c: List<String>) {
    val cn = c.ifEmpty3 { null }
    cn checkType { _<List<String>?>() }

    val cs = c.ifEmpty3 { listOf("x") }
    cs checkType { _<List<String>>() }
}

/* GENERATED_FIR_TAGS: classDeclaration, funWithExtensionReceiver, functionDeclaration, functionalType, ifExpression,
infix, inline, lambdaLiteral, localProperty, nullableType, propertyDeclaration, starProjection, stringLiteral,
thisExpression, typeConstraint, typeParameter, typeWithExtension */
