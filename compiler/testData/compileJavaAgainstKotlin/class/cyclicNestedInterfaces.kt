// ISSUE: KT-93473

// FILE: p/C.java
package p;

public class C {
    public In.Q x;
    public interface In extends In.Q { interface Q extends In {} }
}

// FILE: p/main.kt
package p

fun test(c: C) = c.x
