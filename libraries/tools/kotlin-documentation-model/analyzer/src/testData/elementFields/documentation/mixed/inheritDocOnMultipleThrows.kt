// MODULE: main
// FILE: sample/ParentInKotlin.kt
package sample

/**
 * Sample description from parent
 */
open class ParentInKotlin {
    /**
     * parent function docs
     * @throws java.lang.RuntimeException runtime
     * @throws java.lang.Exception exception
     */
    open fun parentFun() {}
}

// FILE: sample/ChildInJava.java
package sample;

public class ChildInJava extends ParentInKotlin {
    /**
     * Start {@inheritDoc} end
     * @throws java.lang.RuntimeException Testing {@inheritDoc}
     */
    @Override
    public void parentFun() {}
}
