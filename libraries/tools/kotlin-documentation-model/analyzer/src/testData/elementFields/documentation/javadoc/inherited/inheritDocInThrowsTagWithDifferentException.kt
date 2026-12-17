// MODULE: main
// FILE: sample/Superclass.java
package sample;

public class Superclass {
    /**
     * Sample super method
     *
     * @throws RuntimeException super throws
     */
    public String test() {
        return "";
    }
}

// FILE: sample/Subclass.java
package sample;

public class Subclass extends Superclass {
    /**
     * Sample sub method. {@inheritDoc}
     *
     * @throws RuntimeException because i can, {@inheritDoc}
     * @throws IllegalStateException this should be it {@inheritDoc}
     */
    @Override
    public String test() {
        return super.test();
    }
}
