// MODULE: main
// FILE: sample/KotlinBase.kt
package sample

/** Base KDoc for the interface. */
interface KotlinBase {
    /** Base KDoc for bar. */
    fun bar()
}

/** Base KDoc for the base class. */
open class Middle : KotlinBase {
    /** Overridden KDoc for bar in the middle. */
    override fun bar() {}

    /** Base KDoc for baz. */
    open fun baz() {}
}

// FILE: sample/JavaBase.java
package sample;

public class JavaBase {
    /** Inherited JavaDoc for foo. */
    public void foo() {}
}

// FILE: sample/Impl.kt
package sample

class Impl : Middle(), JavaBase() {
    // inherits KDoc for bar from Middle.bar
    override fun bar() {}

    // inherits JavaDoc for foo from JavaBase.foo
    override fun foo() {}

    /** Own KDoc wins over the inherited one. */
    override fun baz() {}
}
