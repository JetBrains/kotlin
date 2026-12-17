// MODULE: main
// FILE: sample/Superclass.java
package sample;

public class Superclass {
    /**
     * Sample super method
     *
     * @return super string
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
     * @return "sample string". {@inheritDoc}
     */
    @Override
    public String test() {
        return super.test();
    }
}
