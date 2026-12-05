// MODULE: main
// FILE: sample/Test.java
package sample;

/// Links:
/// - a module [java.base/] TODO unresolved Java module
/// - a package [java.util]
/// - a class [String]
/// - a field [String#CASE_INSENSITIVE_ORDER]
/// - a method [String#chars()]
/// - [the `java.base` module][java.base/] TODO unresolved Java module
/// - [the `java.util` package][java.util]
/// - [a class][String]
/// - [a field][String#CASE_INSENSITIVE_ORDER]
/// - [a method][String#chars()]
/// - a missing declaration [Missing]
/// - [a missing label][Missing]
///
/// @see Test
/// @see Missing
/// @throws IllegalStateException never thrown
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
