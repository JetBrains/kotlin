// MODULE: main
// FILE: sample/BaseClass1.java
package sample;

public class BaseClass1 {
    /** B1 */
    public void x() { }
}

// FILE: sample/Interface1.java
package sample;

public interface Interface1 {
    /** I1 */
    public void x() {}
}

// FILE: sample/X.java
package sample;

public class X extends BaseClass1 implements Interface1 {
    public void x() { }
}
