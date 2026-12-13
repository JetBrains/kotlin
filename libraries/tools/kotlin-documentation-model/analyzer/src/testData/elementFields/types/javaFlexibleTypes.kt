// MODULE: main
// FILE: org/jetbrains/annotations/NotNull.java
package org.jetbrains.annotations;

public @interface NotNull {}

// FILE: org/jetbrains/annotations/Nullable.java
package org.jetbrains.annotations;

public @interface Nullable {}

// FILE: example/JavaTypes.java
package example;

import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class JavaTypes<T> {
    public String platform;
    public List<String> collection;
    public Map<String, List<T>> nested;
    public String[] array;
    public T typeParameter;
    public @NotNull String notNull;
    public @Nullable String nullable;
    public int primitive;

    public static String platformString() {
        return "";
    }

    public static List<String> platformList() {
        return null;
    }
}

// FILE: example/KotlinTypes.kt
package example

fun inferredPlatform() = JavaTypes.platformString()

fun inferredPlatformList() = JavaTypes.platformList()
