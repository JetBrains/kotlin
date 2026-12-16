// MODULE: main
// EXCLUDE: sample.JavaHidden, sample.JavaContainer.Nested
// FILE: sample/JavaHidden.java
package sample;

public class JavaHidden {
    public void method() {}
}

// FILE: sample/JavaContainer.java
package sample;

public class JavaContainer {
    public int field = 0;

    public void visibleMethod() {}

    public static class Nested {
        public void nestedMethod() {}
    }
}

// FILE: sample/KotlinUser.kt
package sample

class KotlinSubclass : JavaContainer()
