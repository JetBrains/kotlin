// MODULE: unrelated
// FILE: unrelated/Unrelated.java
package unrelated;

public class Unrelated {
    public void foo() {}
}

// MODULE: main
// FILE: sample/JavaClass.java
package sample;

/**
 * The `main` module does not depend on the `unrelated` one, so the links must stay unresolved:
 * {@link unrelated.Unrelated} and {@link unrelated.Unrelated#foo()}
 */
public class JavaClass {
}
