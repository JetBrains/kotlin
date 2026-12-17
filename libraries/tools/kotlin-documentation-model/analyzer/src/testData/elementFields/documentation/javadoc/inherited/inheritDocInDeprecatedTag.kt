// MODULE: main
// FILE: sample/Superclass.java
package sample;

public class Superclass {
    /**
     * Sample super method
     *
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
     *
     * @deprecated do not use, {@inheritDoc}
     */
    @Override
    public String test() {
        return super.test();
    }
}
