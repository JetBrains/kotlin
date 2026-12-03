// MODULE: main
// FILE: sample/Test.java
package sample;

/**
 * Snippet without attributes.
 * {@snippet :
 *     val indented = "value"
 *     val other = 1
 * }
 */
public class Test {
    /**
     * Snippet with an attribute without a value and markup without attributes.
     * {@snippet lang :
     * val highlighted = "value" // @highlight
     * val flagged = "value" // @highlight substring
     * val malformed = "value" // @
     * val two = "value" // @highlight substring="value" @replace regex="v" replacement="w"
     * }
     */
    public int field;
}
