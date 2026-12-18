// ISSUE: KT-91070
// EMIT_JVM_TYPE_ANNOTATIONS
// RENDER_ANNOTATIONS
// WITH_STDLIB

// MODULE: lib
// FILE: Anno.java
package bar;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.TYPE_USE)
@Retention(RetentionPolicy.RUNTIME)
public @interface Anno {
    String value();
}

// FILE: Box.java
package bar;

public class Box<T extends @Anno("bound") Number> {}

// FILE: JavaApi.java
package bar;

public class JavaApi {
    public static Box raw() { return null; }

    public static @Anno("raw") Box annotatedRaw() { return null; }

    public static Box<@Anno("argument") Integer> parameterized() { return null; }
}

// MODULE: main(lib)
// FILE: main.kt
package foo

import bar.JavaApi

class Kotlin {
    // The erased bound must not produce an annotation on a nonexistent type argument.
    fun raw() = JavaApi.raw()

    // The annotation on the raw Box itself should survive.
    fun annotatedRaw() = JavaApi.annotatedRaw()

    // A real type argument's annotation should survive.
    fun parameterized() = JavaApi.parameterized()
}
