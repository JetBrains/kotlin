// MODULE: main
// FILE: sample/Superclass.java
package sample;

public class Superclass {
    /**
     *
     * @param xd String superclass
     * @param asd Integer superclass
     */
    public void test2(String xd, Integer asd) {
    }
}

// FILE: sample/Subclass.java
package sample;

public class Subclass extends Superclass {
    /**
     *
     * @param asd2 integer subclass, {@inheritDoc}
     * @param xd2 string subclass, {@inheritDoc}
     */
    public void test2(String xd2, Integer asd2) {
    }
}
