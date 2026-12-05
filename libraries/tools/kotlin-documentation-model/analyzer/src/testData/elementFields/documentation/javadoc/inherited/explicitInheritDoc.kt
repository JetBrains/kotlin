// MODULE: main
// FILE: sample/Base.java
package sample;

public interface Base {
    /** Base doc. */
    void m();
}

// FILE: sample/Impl.java
package sample;

public class Impl implements Base {
    /** Prefix. {@inheritDoc} Suffix. */
    public void m() {}
}
