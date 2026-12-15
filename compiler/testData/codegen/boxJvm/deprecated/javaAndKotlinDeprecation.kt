// TARGET_BACKEND: JVM
// WITH_STDLIB

// FILE: Base.java

public interface Base {
    @java.lang.Deprecated
    @kotlin.Deprecated(message = "Kotlin Deprecated", level = kotlin.DeprecationLevel.ERROR)
    String javaFirst();

    @kotlin.Deprecated(message = "Kotlin Deprecated", level = kotlin.DeprecationLevel.HIDDEN)
    @java.lang.Deprecated
    String kotlinFirst();

    /** @deprecated Use the replacement. */
    @kotlin.Deprecated(message = "Kotlin Deprecated", level = kotlin.DeprecationLevel.ERROR)
    String docAndKotlin();

    @java.lang.Deprecated
    String javaOnly();

    /** @deprecated Use the replacement. */
    String docOnly();
}

// FILE: Implementation.java

public class Implementation implements Base {
    public String javaFirst() { return "OK"; }
    public String kotlinFirst() { return "OK"; }
    public String docAndKotlin() { return "OK"; }
    public String javaOnly() { return "OK"; }
    public String docOnly() { return "OK"; }
}

// FILE: main.kt

interface Derived : Base

class Delegated(base: Base) : Base by base

fun box(): String {
    val delegated = Delegated(Implementation())
    val expected = listOf(
        Triple("javaFirst", "Kotlin Deprecated", DeprecationLevel.ERROR),
        Triple("kotlinFirst", "Kotlin Deprecated", DeprecationLevel.HIDDEN),
        Triple("docAndKotlin", "Kotlin Deprecated", DeprecationLevel.ERROR),
        Triple("javaOnly", "Deprecated in Java", DeprecationLevel.WARNING),
        Triple("docOnly", "Deprecated in Java", DeprecationLevel.WARNING),
    )
    for ((name, message, level) in expected) {
        val method = Delegated::class.java.getDeclaredMethod(name)
        val annotation = method.getAnnotation(Deprecated::class.java) ?: return "Missing deprecation on $name"
        if (annotation.message != message) return "Wrong message on $name: ${annotation.message}"
        if (annotation.level != level) return "Wrong level on $name: ${annotation.level}"
    }
    return "OK"
}
