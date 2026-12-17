// MODULE: main
// FILE: sample/Parent.java
package sample;

/**
 * Sample description from parent
 */
public class Parent {
    /**
     * parent function docs
     * @see java.lang.String for details
     */
    public void parentFunction() {}
}

// FILE: sample/Child.kt
package sample

class Child : Parent() {
    override fun parentFunction() {}
}
