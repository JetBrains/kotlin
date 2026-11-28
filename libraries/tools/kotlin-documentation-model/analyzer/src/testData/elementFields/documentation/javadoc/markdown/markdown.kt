// MODULE: main
// FILE: sample/Test.java
package sample;

/// A _Markdown_ class with a [Test] link, a [custom label][Test] and `code`.
///
/// A second paragraph with HTML:
/// <b>embedded</b>
///
/// An indented code block:
///
///     val code = "block"
public class Test {
    /// Field doc.
    public int field;

    /// Method doc with a [Test] link and {@code inline}.
    ///
    /// @param p parameter of type [Test]
    /// @return the [field] value
    /// @throws IllegalStateException never thrown
    /// @see Test
    public int m(int p) {
        return field;
    }
}