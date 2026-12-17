// MODULE: main
// FILE: sample/Superclass.java
package sample;

public class Superclass {
    /**
     * Sample super method
     *
     * @see java.lang.String super see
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
     * @see java.lang.String string, {@inheritDoc}
     */
    @Override
    public String test() {
        return super.test();
    }
}
