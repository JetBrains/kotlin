// MODULE: main
// FILE: sample/ParentInKotlin.kt
package sample

/**
 * Sample description from parent
 */
open class ParentInKotlin {
    /**
     * parent function docs
     * @param fst first docs
     * @param snd second docs
     */
    open fun parentFun(fst: String, snd: Int) {}
}

// FILE: sample/ChildInJava.java
package sample;

import org.jetbrains.annotations.NotNull;

public class ChildInJava extends ParentInKotlin {
    /**
     * @param fst start {@inheritDoc} end
     * @param snd start {@inheritDoc} end
     */
    @Override
    public void parentFun(@NotNull String fst, int snd) {}
}
