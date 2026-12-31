// TARGET_BACKEND: JVM
// ISSUE: KT-91583
// DISABLE_JAVA_FACADE
// javac rejects these arguments. They must not wrap around, so the annotations fall back to the default values.

// FILE: p/WithDefaults.java
package p;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
@Retention(RetentionPolicy.RUNTIME)
public @interface WithDefaults {
    byte b() default 7;
    short s() default 7;
    char c() default 'x';
}

// FILE: p/Api.java
package p;

public interface Api {
    @WithDefaults(b = 127, s = 32767, c = 122)
    String inRange();

    @WithDefaults(b = 128)
    String byteOutOfRange();

    @WithDefaults(s = -32769)
    String shortOutOfRange();

    @WithDefaults(c = -1)
    String charOutOfRange();
}

// FILE: main.kt
package p

class Delegator(api: Api) : Api by api
