// MODULE: main
// FILE: sample/Base.java
package sample;

public interface Base {
    /**
     * Base doc.
     * @param a base a
     * @param b base b
     * @param <R> base R
     */
    <R> R m(int a, int b);

    /** @param original base original */
    void renamed(int original);
}

// FILE: sample/Impl.java
package sample;

public class Impl implements Base {
    public <R> R m(int a, int b) { return null; }

    public void renamed(int changed) {}
}

// FILE: sample/PartialImpl.java
package sample;

public class PartialImpl implements Base {
    /**
     * Own doc.
     * @param a own a
     * @param b {@inheritDoc}
     */
    public <R> R m(int a, int b) { return null; }

    public void renamed(int original) {}
}

// FILE: sample/KotlinImpl.kt
package sample

class KotlinImpl : Base {
    override fun <R> m(a: Int, b: Int): R = TODO()
    override fun renamed(changed: Int) {}
}
