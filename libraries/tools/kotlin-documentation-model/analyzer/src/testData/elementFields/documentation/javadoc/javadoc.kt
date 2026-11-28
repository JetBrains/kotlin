// MODULE: main
// FILE: sample/Test.java
package sample;

/**
 * Java class with <b>raw HTML</b> and an {@code inline} tag.
 * A <a href="https://example.com">link</a> too.
 */
public class Test {
    /**
     * Field doc.
     */
    public int field;

    /**
     * Method doc with a {@link Test} link and {@inheritDoc}.
     *
     * @param p param doc
     * @return return doc
     * @throws java.lang.IllegalStateException never thrown
     * @see Test
     */
    public int m(int p) {
        return p;
    }

    public void plain() {}
}
