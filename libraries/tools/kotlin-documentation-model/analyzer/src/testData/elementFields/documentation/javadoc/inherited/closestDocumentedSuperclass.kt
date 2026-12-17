// MODULE: main
// FILE: sample/BaseClass1.java
package sample;

public class BaseClass1 {
    /** B1 */
    public void x() { }
}

// FILE: sample/BaseClass2.java
package sample;

public class BaseClass2 extends BaseClass1 {
    /** B2 */
    public void x() { }
}

// FILE: sample/X.java
package sample;

public class X extends BaseClass2 {
    public void x() { }
}
