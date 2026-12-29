// TARGET_BACKEND: JVM
// ISSUE: KT-93469
// FILE: p/Value.java
package p;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

@Retention(RetentionPolicy.RUNTIME)
public @interface Value {
    int value();
}

// FILE: p/I.java
package p;

public interface I {
    boolean FLAG = true;

    @Value(FLAG ? 1 : 2)
    void f();
}

// FILE: test.kt
import p.*

class Delegated(i: I) : I by i

fun box(): String {
    val value = Delegated::class.java.getMethod("f").getAnnotation(Value::class.java)?.value
    return if (value == 1) "OK" else "FAIL: $value"
}
