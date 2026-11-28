// MODULE: main
// FILE: sample/JavaBase.java
package sample;

public class JavaBase {
    /** Inherited JavaDoc for foo. */
    public void foo() {}
}

// FILE: sample/KotlinImpl.kt
package sample

class KotlinImpl : JavaBase() {
    // inherits JavaDoc for foo from JavaBase.foo
    override fun foo() {}
}