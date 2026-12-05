// MODULE: main
// FILE: sample/Test.java
package sample;

/// Links: [field], [m], [Test#m(int)], [Missing], [label][Missing] and [label][Test].
///
/// @see [Test]
/// @see [Missing]
/// @throws [IllegalStateException] never thrown
public class Test {
    /// Field doc with a snippet: {@snippet : val x = 1 }
    public int field;

    /// Method doc.
    ///
    /// @param p the parameter
    /// @param <R> the result type
    public <R> R m(int p) {
        return null;
    }
}
