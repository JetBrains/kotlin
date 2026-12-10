// ISSUE: KT-91284

// FILE: ValueWithExplicit.java
import lombok.Value;

@Value(staticConstructor = "of")
public class ValueWithExplicit {
    int a;

    public ValueWithExplicit(int a) {
        this.a = a + 1;
    }

    static void javaUsage() {
        ValueWithExplicit direct = new ValueWithExplicit(1);
        ValueWithExplicit viaStaticConstructor = ValueWithExplicit.of(1);
    }
}

// FILE: test.kt

import kotlin.test.assertEquals

fun box(): String {
    ValueWithExplicit.javaUsage()

    // Static factory should be still generated, even with an existing constructor
    assertEquals(ValueWithExplicit(1), ValueWithExplicit.of(1))
    return "OK"
}
