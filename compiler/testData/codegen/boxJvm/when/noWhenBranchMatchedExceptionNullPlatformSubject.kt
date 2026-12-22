// TARGET_BACKEND: JVM
// WITH_STDLIB
// LANGUAGE: +NoWhenBranchMatchedExceptionWithMessage
// ISSUE: KT-92461
// IGNORE_BACKEND: JVM
// ^ KT-92461: throws NullPointerException
// FILE: J.java
public class J {
    public static <T> T nothing() { return null; }
    public static Boolean nullBoolean() { return null; }
}

// FILE: box.kt
sealed interface Event
object Stop : Event

enum class E { A, B }

fun testSealed() {
    when (J.nothing<Event>()) {
        Stop -> {}
    }
}

fun testSealedWithVal(): String {
    return when (val v = J.nothing<Event>()) {
        is Stop -> v.toString()
    }
}

fun testEnum(): String {
    return when (J.nothing<E>()) {
        E.A -> "A"
        E.B -> "B"
    }
}

fun testBoolean(): String {
    return when (J.nullBoolean()) {
        true -> "true"
        false -> "false"
    }
}

fun check(name: String, block: () -> Unit): String? {
    try {
        block()
    } catch (e: NoWhenBranchMatchedException) {
        val m = e.message
        if (m != "No branch matched for subject: null") return "$name: wrong message: $m"
        return null
    } catch (e: Throwable) {
        return "$name: expected NoWhenBranchMatchedException, got $e"
    }
    return "$name: exception was expected"
}

fun box(): String {
    check("sealed") { testSealed() }?.let { return it }
    check("sealedWithVal") { testSealedWithVal() }?.let { return it }
    check("enum") { testEnum() }?.let { return it }
    check("boolean") { testBoolean() }?.let { return it }
    return "OK"
}
