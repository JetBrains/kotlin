// MODULE: main
// FILE: sample/Test.java
package sample;

import java.util.List;

/**
 * {@snippet :
 * // @link substring="System.out" target="System#out" region
 * System.out.println("Hello World!");
 * System.out.println("link"); // @link substring="println" target="java.io.PrintStream#println(String)"
 *
 * List<String> items = new ArrayList<>(); // @link regex="\bList" target="List"
 * items.stream() // @link substring="stream" target="java.util.Collection#stream()"
 *     .filter(s -> !s.isEmpty())
 *     .map(String::toUpperCase) // @link substring="String" target="String"
 *     .forEach(System.out::println); // @end
 *
 * processItems(items); // @link substring="processItems" target="#processItems(List)"
 * }
 */
public class Test {
    /**
     * process items function
     */
    public void processItems(List<String> items) {}
}
