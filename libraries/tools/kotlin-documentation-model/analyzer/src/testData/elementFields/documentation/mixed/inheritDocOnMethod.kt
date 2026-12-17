// MODULE: main
// FILE: sample/ParentInKotlin.kt
package sample

/**
 * Sample description from parent
 */
open class ParentInKotlin {
    /**
     * parent `function docs` with a link to [defaultString][java.lang.String]
     *
     * ```
     * code block
     * ```
     */
    open fun parentFun() {}
}

// FILE: sample/ChildInJava.java
package sample;

public class ChildInJava extends ParentInKotlin {
    /**
     * {@inheritDoc}
     */
    @Override
    public void parentFun() {}
}
