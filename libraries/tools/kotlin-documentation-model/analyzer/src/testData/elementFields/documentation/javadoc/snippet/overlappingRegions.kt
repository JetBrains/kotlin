// TODO KT-92988: `@replace` is not applied; external snippet text is empty
// MODULE: main
// FILE: sample/Test.java
package sample;

/**
 * {@snippet file="OverlappingRegions.java" region="snippetBody"}
 */
public class Test {}

// FILE: sample/snippet-files/OverlappingRegions.java
package sample;

public class OverlappingRegions {
    public void example() {
        // @replace region="replacePassword" regex="secret\d+" replacement="***"
        String password1 = "secret123";
        // @start region="snippetBody"
        System.out.println("Processing:");
        // @highlight region="highlightData" substring="data"
        String password2 = "secret123";
        String data = "important data";
        // @end region="replacePassword"
        String password3 = "secret123"; // @end region="highlightData"
        System.out.println(data);
        // @end region="snippetBody"
    }
}
