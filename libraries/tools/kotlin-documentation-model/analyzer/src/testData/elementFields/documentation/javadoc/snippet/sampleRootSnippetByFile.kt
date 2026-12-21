// TODO KT-92988: external snippet text is empty
// MODULE: main
// SAMPLE_ROOTS: snippets
// FILE: example/Test.java
package example;

/**
 * {@snippet file="WholeFileSnippet.java"}
 */
public class Test {}

// FILE: snippets/WholeFileSnippet.java
package snippets;

import java.util.*;

public class WholeFileSnippet {
    public static void processData() {
        List<String> items = new ArrayList<>();
        items.add("item1");
        items.add("item2");
    }
}
