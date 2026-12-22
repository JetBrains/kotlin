// TODO KT-92988: external snippet text is empty
// MODULE: main
// SAMPLE_ROOTS: snippets
// FILE: example/Test.java
package example;

/**
 * {@snippet file="ExternalSnippets.java" region="configSetup"}
 */
public class Test {}

// FILE: snippets/ExternalSnippets.java
public class ExternalSnippets {
    public static void snippetFunction() {

        // @start region="configSetup"
        Config config = new Config();
        config.setEnabled(true);
        // @end region="configSetup"

        // @start region="validation"
        if (value != null && value.length() > 0) {
            return true;
        }
        // @end
    }
}
