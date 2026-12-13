// ISSUE: KT-91284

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

    // Lombok never changes the visibility of an explicit constructor,
    // even if a static factory with the same signature is generated next to it.
    assertEquals(1, AllArgsNoneWithExplicit(1).x)
    return "OK"
}
