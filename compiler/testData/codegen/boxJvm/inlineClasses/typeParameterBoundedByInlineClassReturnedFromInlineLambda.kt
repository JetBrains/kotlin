// TARGET_BACKEND: JVM
// IGNORE_BACKEND: JVM
// WITH_STDLIB

@JvmInline
value class W<T>(val t: T)

@JvmInline
value class V(val s: String)

@JvmInline
value class I(val x: Int)

@JvmInline
value class A(val i: I)

@JvmInline
value class S<T : CharSequence>(val t: T)

inline fun <R> myRun(block: () -> R): R = block()

fun <T : W<*>> passThrough(t: T): T = Unit.let { t }
fun <T : W<*>> unwrap(w: W<T>): T = Unit.let { w.t }
fun <T : W<*>> unwrapViaLocal(w: W<T>): T = Unit.let { val x: T = w.t; x }
fun <T : W<*>> unwrapViaRun(w: W<T>): T = run { w.t }
fun <T : W<*>> unwrapViaMyRun(w: W<T>): T = myRun { w.t }
fun <T : W<*>> unwrapNullable(w: W<T>?): T? = Unit.let { w?.t }
fun <T : S<*>> unwrapBounded(w: W<T>): T = Unit.let { w.t }
fun <T : Result<*>> unwrapResult(r: Result<T>): T = Unit.let { r.getOrThrow() }
fun <T : W<*>> passThroughNullableViaMyRun(t: T?): T? = myRun { t }
fun <T : W<*>, U : T> passThroughNestedViaMyRun(u: U): U = myRun { u }
fun <T : W<*>, U : T> passThroughNestedNullableViaMyRun(u: U?): U? = myRun { u }
fun <T : V> passThroughNonNullUnderlyingNullableViaMyRun(t: T?): T? = myRun { t }
fun <T : V, U : T> passThroughNestedNonNullUnderlyingViaMyRun(u: U): U = myRun { u }
fun <T : V, U : T> passThroughNestedNonNullUnderlyingNullableViaMyRun(u: U?): U? = myRun { u }
fun <T : A> passThroughPrimitiveUnderlyingNullableViaMyRun(t: T?): T? = myRun { t }

fun check(name: String, block: () -> Boolean): String? =
    try {
        if (block()) null else "$name: wrong value"
    } catch (e: Throwable) {
        "$name: $e"
    }

fun box(): String {
    val nested = W(W("OK"))
    val nestedResult: Result<Result<Int>> = Result.success(Result.success(42))
    val failures = listOfNotNull(
        check("passThrough") { passThrough(W("OK")).t == "OK" },
        check("unwrap") { unwrap(nested).t == "OK" },
        check("unwrapViaLocal") { unwrapViaLocal(nested).t == "OK" },
        check("unwrapViaRun") { unwrapViaRun(nested).t == "OK" },
        check("unwrapViaMyRun") { unwrapViaMyRun(nested).t == "OK" },
        check("unwrapNullable") { unwrapNullable(nested)?.t == "OK" },
        check("unwrapBounded") { unwrapBounded(W(S("OK"))).t == "OK" },
        check("unwrapResult") { unwrapResult(nestedResult).getOrNull() == 42 },
        check("passThroughNullableViaMyRun") { passThroughNullableViaMyRun(W("OK"))?.t == "OK" },
        check("passThroughNestedViaMyRun") { passThroughNestedViaMyRun(W("OK")).t == "OK" },
        check("passThroughNestedNullableViaMyRun") { passThroughNestedNullableViaMyRun(W("OK"))?.t == "OK" },
        check("passThroughNonNullUnderlyingNullableViaMyRun") { passThroughNonNullUnderlyingNullableViaMyRun(V("OK"))?.s == "OK" },
        check("passThroughNestedNonNullUnderlyingViaMyRun") { passThroughNestedNonNullUnderlyingViaMyRun(V("OK")).s == "OK" },
        check("passThroughNestedNonNullUnderlyingNullableViaMyRun") { passThroughNestedNonNullUnderlyingNullableViaMyRun(V("OK"))?.s == "OK" },
        check("passThroughPrimitiveUnderlyingNullableViaMyRun") { passThroughPrimitiveUnderlyingNullableViaMyRun(A(I(42)))?.i?.x == 42 },
    )
    return if (failures.isEmpty()) "OK" else failures.joinToString("\n")
}
