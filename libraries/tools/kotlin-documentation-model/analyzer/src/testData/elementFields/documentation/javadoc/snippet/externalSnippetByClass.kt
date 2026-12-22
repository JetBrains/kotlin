// TODO KT-92988: external snippet text is empty
// MODULE: main
// FILE: sample/Test.java
package sample;

/**
 * {@snippet class="CalculatorSnippet"}
 */
public class Test {}

// FILE: sample/snippet-files/CalculatorSnippet.java
public class CalculatorSnippet {
    public int add(int a, int b) {
        return a + b;
    }
}
