// TARGET_BACKEND: JVM
// WITH_STDLIB
// USE_PSI_JAVA_FACADE: false
// The PSI Java facade also resolves `B.X` to the constant `A.X` behind the `@JvmField` of the companion of `B`.
// A Kotlin companion property with a backing field is a static field of its outer class, so it hides an inherited
// constant of the same name, while a property without a backing field does not (JLS 8.3). Without `@JvmField` the field
// is private: it hides the constant too, but it is not inherited itself. In an interface it stays in the companion class.
// FILE: A.kt
open class A {
    companion object {
        const val X = "ancestor"
        const val Z = "ancestor"
        const val PRIVATE = "ancestor"
    }
}

interface I {
    companion object {
        const val W = "ancestor"
    }
}

// FILE: B.kt
open class B : A() {
    companion object {
        @JvmField var X = "child"
        val Z: String get() = "child"
        val PRIVATE = "child"
    }
}

interface J : I {
    companion object {
        val W = "child"
    }
}

// FILE: r/Other.java
package r;

public class Other {
    public static final String PRIVATE = "import";
}

// FILE: D.java
import static r.Other.PRIVATE;

public class D extends B implements J {
    public static final String QUALIFIED = B.X;
    public static final String SIMPLE = X;
    public static final String ACCESSOR_ONLY = Z;
    public static final String IMPORTED = PRIVATE;
    public static final String FROM_INTERFACE = W;
}

// FILE: test.kt
const val K = D.ACCESSOR_ONLY
const val IMPORTED = D.IMPORTED
const val FROM_INTERFACE = D.FROM_INTERFACE

fun box(): String {
    val qualified: String? = D.QUALIFIED
    val simple: String? = D.SIMPLE
    if (qualified != "child") return "FAIL qualified: $qualified"
    if (simple != "child") return "FAIL simple: $simple"
    if (K != "ancestor") return "FAIL accessor-only: $K"
    if (IMPORTED != "import") return "FAIL imported: $IMPORTED"
    if (FROM_INTERFACE != "ancestor") return "FAIL from interface: $FROM_INTERFACE"
    return "OK"
}
