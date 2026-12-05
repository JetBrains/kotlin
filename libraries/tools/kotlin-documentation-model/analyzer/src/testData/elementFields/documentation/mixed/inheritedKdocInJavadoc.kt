// MODULE: main
// FILE: sample/KotlinBase.kt
package sample

/** Inherited KDoc for the base. */
open class KotlinBase {
    /** Inherited KDoc for foo. */
    open fun foo() {}
}

// FILE: sample/JavaImpl.java
package sample;

public class JavaImpl extends KotlinBase {
    // inherits KDoc for foo from KotlinBase.foo
    @Override
    public void foo() {}
}