// MODULE: main
// FILE: sample/Test.java
package sample;

public class Test {
    /// Code block on a field:
    /// ```
    /// int x = 1;
    /// if (x > 0) {
    ///     x--;
    /// }
    /// ```
    public int field;

    /// Code block on a method:
    /// ```java
    /// for (int i = 0; i < 10; i++) {
    ///     System.out.println(i);
    /// }
    /// ```
    /// Text after the block.
    public void method() {}

    public static class Nested {
        /// Code block on a nested member:
        /// ```
        /// class A {
        ///     void f() {}
        /// }
        /// ```
        public void nestedMethod() {}
    }
}
