// TODO KT-92988: external snippet text is empty
// MODULE: main
// FILE: sample/Test.java
package sample;

/**
 * {@snippet file="MySnippet.java"}
 */
public class Test {}

// FILE: sample/snippet-files/MySnippet.java
public class MySnippet {
    private void exampleMethod() {
        String message = "Hello from external snippet";
        System.out.println(message);
    }
}
