// TODO KT-92988: `@replace` is not applied
// MODULE: main
// FILE: sample/Test.java
package sample;

/**
 * Snippet documentation.
 * {@snippet lang="kotlin" :
 * val value = "plain"
 * }
 */
public class Test {
    /**
     * External snippet.
     * {@snippet file="External.kt" region="body"}
     */
    public int field;

    /**
     * Snippet markup.
     * {@snippet lang="kotlin" :
     * val highlighted = "value" // @highlight substring="value" type="bold"
     * val replaced = "old" // @replace substring="old" replacement="new"
     * val linked = "value" // @link substring="value" target="String"
     * }
     */
    public void method() {}
}
