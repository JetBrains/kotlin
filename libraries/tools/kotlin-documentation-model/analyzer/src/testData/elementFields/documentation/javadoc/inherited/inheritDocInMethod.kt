// MODULE: main
// FILE: sample/Superclass.java
package sample;

public class Superclass {
    /**
     * Sample super method
     *
     * @return super string
     * @throws RuntimeException super throws
     * @see java.lang.String super see
     * @deprecated super deprecated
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
     */
    @Override
    public String test() {
        return super.test();
    }
}
