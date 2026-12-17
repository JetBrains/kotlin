// MODULE: main
// FILE: sample/Test.java
package sample;

/**
 * {@snippet file="HybridSnippet.java" region="example" :
 * String result = "processed";
 * }
 */
public class Test {}

// FILE: sample/snippet-files/HybridSnippet.java
package sample;

public class HybridSnippet {
    public void example() {
        // @start region="example"
        String result = "data"; // @replace substring="data" replacement="processed"
        // @end
    }
}
