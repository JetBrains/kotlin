// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error class E1
error class E2

fun <M> materialize(): M = null!!
fun <U> id(x: U): U = x
fun fail(): Nothing = null!!

fun testIf(c: Boolean, s: String, i: Int, e1: E1, e2: E2, u1: String | E1, n: String? | E1) {
    val a = if (c) u1 else e2
    val b = if (c) u1 else i
    val d = if (c) u1 else null
    val f = if (c) e1 else null
    val g = if (c) e1 else fail()
    val h = if (c) n else e2
    val j: String | E1 = if (c) materialize() else e1
    val k = if (c) id(s) else id(e1)
    val l = if (c) id(u1) else id(e2)
}

fun testWhen(i: Int, s: String, e1: E1, e2: E2, u1: String | E1) {
    val a = when (i) {
        0 -> u1
        1 -> e2
        2 -> null
        else -> fail()
    }
    val b = when (i) {
        0 -> e1
        1 -> e2
        else -> fail()
    }
    val c: String | E1 | E2 <!INITIALIZER_TYPE_MISMATCH!>=<!> when (i) {
        0 -> materialize()
        1 -> e2
        else -> u1
    }
}

fun testElvis(s: String, ns: String?, e1: E1, e2: E2, u1: String | E1, n: String? | E1, ne: E1?) {
    val a = ns ?: e1
    val a1: String | E1 <!INITIALIZER_TYPE_MISMATCH!>=<!> ns ?: e1
    val b = n ?: e2
    val b1: String | E1 | E2 <!INITIALIZER_TYPE_MISMATCH!>=<!> n ?: e2
    val c = n ?: s
    val c1: String | E1 = n ?: s
    val d = ne ?: s
    val f = ne ?: e2
    val g = n ?: return
    val h = ns ?: u1
    val j = n <!USELESS_ELVIS!>?: null<!>
}

fun testTry(s: String, e1: E1, e2: E2, u1: String | E1) {
    val a = try { s } catch (e: Exception) { e1 }
    val a1: String | E1 = try { s } catch (e: Exception) { e1 }
    val b = try { u1 } catch (e: Exception) { e2 } finally { }
    val c = try { e1 } catch (e: Exception) { e2 }
    val d = try { u1 } catch (e: Exception) { null }
    val f = try { e1 } catch (e: Exception) { fail() }
}

fun testNotNullAssertion(n: String? | E1, ne: E1?) {
    val a = n!!
    val b = ne!!
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, elvisExpression, equalityExpression, functionDeclaration,
ifExpression, integerLiteral, localProperty, nullableType, propertyDeclaration, smartcast, tryExpression, typeParameter,
whenExpression, whenWithSubject */
