// MODULE: main
// FILE: sample/ParentInKotlin.kt
package sample

/**
 * Sample description from parent
 */
open class ParentInKotlin {
    /**
     * parent `function docs`
     *
     * ```
     * code block
     * ```
     * @see java.lang.String for details
     */
    open fun parentFun() {}
}

// FILE: sample/ChildInJava.java
package sample;

public class ChildInJava extends ParentInKotlin {
    @Override
    public void parentFun() {}
}
