// ISSUE: KT-92722
// TARGET_BACKEND: JVM
// WITH_STDLIB
// FILE: A.java
import lombok.experimental.SuperBuilder;

@SuperBuilder
public sealed class A permits B { private String c; }

// FILE: B.java
import lombok.experimental.SuperBuilder;

@SuperBuilder
public non-sealed class B extends A {}

// FILE: box.kt
fun box(): String {
    val m = A.<!UNRESOLVED_REFERENCE!>builder<!>()
    return "OK"
}
