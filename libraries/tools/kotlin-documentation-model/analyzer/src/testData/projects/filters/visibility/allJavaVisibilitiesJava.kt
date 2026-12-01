// VISIBILITIES: PUBLIC, PACKAGE_PROTECTED, PACKAGE_PRIVATE, PRIVATE
// MODULE: main
// FILE: sample/A.java
package sample;

public class A {
    private int privateField = 1;
    protected int protectedField = 2;
    int packagePrivateField = 3;
    public int publicField = 4;
    public int fieldToOverride = 5;

    private int privateMethod() { return 6; }
    protected int protectedMethod() { return 7; }
    int packagePrivateMethod() { return 8; }
    public int publicMethod() { return 9; }
    public int methodToOverride() { return 10; }
}

// FILE: sample/B.java
package sample;

public class B extends A {
    @Override
    public int fieldToOverride = 11;

    @Override
    public int methodToOverride() { return 12; }
}

// FILE: sample/C.java
package sample;

public class C extends B
