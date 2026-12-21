// TODO KT-92988: external snippet text is empty
// MODULE: main
// FILE: sample/Test.java
package sample;

/**
 * {@snippet class="AnonymousRegionExample" region="process"}
 */
public class Test {}

// FILE: sample/snippet-files/AnonymousRegionExample.java
public class AnonymousRegionExample {
    // @start region="process"
    String data = "test";
    data = data.toUpperCase();
    // @end
}
