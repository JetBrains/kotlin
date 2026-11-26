// ISSUE: KT-91284
// Review of the PR around KT-91284: Lombok never changes the visibility of an explicit constructor,
// even if a static factory with the same signature is generated next to it.
// `javac` + Lombok 1.18.48 + `javap` give:
//   AllArgsNoneWithExplicit: public AllArgsNoneWithExplicit(int)  (AccessLevel.NONE: nothing is generated at all)
// Since commit "Lombok: hide explicit Java constructors if hidden by static factory" both explicit constructors
// are made private for Kotlin (`hidesExplicitConstructor` ignores both the declared visibility and `access`),
// so the calls below are reported as INVISIBLE_REFERENCE although they work at runtime.

// FILE: AllArgsNoneWithExplicit.java
import lombok.AccessLevel;
import lombok.AllArgsConstructor;

@AllArgsConstructor(staticName = "of", access = AccessLevel.NONE)
public class AllArgsNoneWithExplicit {
    public int x;

    public AllArgsNoneWithExplicit(int x) {
        this.x = x;
    }

    static void javaUsage() {
        new AllArgsNoneWithExplicit(1);
    }
}

// FILE: test.kt

import kotlin.test.assertEquals

fun box(): String {
    AllArgsNoneWithExplicit.javaUsage()
    assertEquals(1, <!INVISIBLE_REFERENCE!>AllArgsNoneWithExplicit<!>(1).x)
    return "OK"
}
