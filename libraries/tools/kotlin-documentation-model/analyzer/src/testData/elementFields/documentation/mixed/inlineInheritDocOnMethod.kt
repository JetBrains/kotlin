// MODULE: main
// FILE: sample/ParentInKotlin.kt
package sample

/**
 * Sample description from parent
 */
open class ParentInKotlin {
    /**
     * parent function docs
     * @see java.lang.String string
     */
    open fun parentFun() {}
}

// FILE: sample/ChildInJava.java
package sample;

public class ChildInJava extends ParentInKotlin {
    /**
     * Start {@inheritDoc} end
     */
    @Override
    public void parentFun() {}
}
