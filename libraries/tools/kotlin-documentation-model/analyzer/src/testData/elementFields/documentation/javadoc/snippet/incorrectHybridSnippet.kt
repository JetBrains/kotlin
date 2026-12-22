// MODULE: main
// FILE: example/Test.java
package example;

/**
 * {@snippet file="HybridSnippet.java" region="example" :
 * String first = "first line is the same"
 * System.out.println("second line is different")
 * System.out.println("third line is the same")
 * }
 */
public class Test {}

// FILE: example/snippet-files/HybridSnippet.java
package example;

public class HybridSnippet {
    public void example() {
        // @start region="example"
        String first = "first line is the same"
        String second = "second line is different"
        System.out.println("third line is the same")
        // @end
    }
}
