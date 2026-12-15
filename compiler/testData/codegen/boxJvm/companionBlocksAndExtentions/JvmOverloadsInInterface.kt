// TARGET_BACKEND: JVM
// CHECK_BYTECODE_LISTING
// LANGUAGE: +CompanionBlocks +CompanionExtensions
// ISSUE: KT-90185
// IGNORE_BACKEND: JVM
// ^ OVERLOADS_INTERFACE is reported on companion block members

// FILE: J.java

public class J {
    public static String test() {
        return I.f() + I.f("c") + I.f("c", "d");
    }
}

// FILE: k.kt

interface I {
    companion {
        @JvmOverloads
        fun f(a: String = "a", b: String = "b") = a + b
    }
}

fun box(): String {
    val fromKotlin = I.f() + I.f("c") + I.f("c", "d")
    if (fromKotlin != "abcbcd") return "Fail Kotlin: $fromKotlin"

    val fromJava = J.test()
    if (fromJava != "abcbcd") return "Fail Java: $fromJava"

    return "OK"
}
