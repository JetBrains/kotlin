// TODO KT-92988: external snippet text is empty
// MODULE: main
// FILE: sample/Test.java
package sample;

/**
 * {@snippet file="RegionExample.java" region="calculation"}
 */
public class Test {}

// FILE: sample/snippet-files/RegionExample.java
public class RegionExample {
    // @start region="calculation"
    int result = multiply(5, 3);
    // @end region="calculation"

    private int multiply(int x, int y) {
        return x * y;
    }
}
