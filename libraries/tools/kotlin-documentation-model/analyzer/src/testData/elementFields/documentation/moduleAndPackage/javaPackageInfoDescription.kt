// MODULE: main
// FILE: sample/BaseClass1.java
package sample;

public class BaseClass1 {
    /** B1 */
    void x() { }
}

// FILE: sample/BaseClass2.java
package sample;

public class BaseClass2 extends BaseClass1 {
    void x() {}
}

// FILE: sample/X.java
package sample;

public class X extends BaseClass2 {
    void x() { }
}

// FILE: sample/package-info.java
/**
 * Here comes description from package-info
 */
package sample;
