// MODULE: main
// FILE: sample/Test.java
package sample;

/**
 * {@summary A {@code Foo} summary.}
 * {@link Test the {@code Test} class},
 * {@index term the {@code index} description}.
 * {@index "multi word phrase" the {@code phrase} description}. Javadoc renders the @index with the `@code` markup removed
 */
public class Test {
    /** {@return the {@link Test} instance, never {@code null}} */
    public Test self() {
        return this;
    }
}
