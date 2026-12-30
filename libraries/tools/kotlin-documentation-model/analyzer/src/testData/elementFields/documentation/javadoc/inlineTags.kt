// MODULE: main
// FILE: sample/Test.java
package sample;

/**
 * Inline tags: {@link Test the test class}, {@linkplain #m(int) the m method},
 * {@value #CONST},
 * {@literal <b>literal</b>},
 * {@index term},
 * {@systemProperty user.home}
 * and {@unknownTag data}.
 *
 * @param <T> type parameter doc
 * @param
 * @serialField name String the serial field
 * @author someone
 */
public class Test<T> {
    /** The constant. */
    public static final int CONST = 42;

    /**
     * Method with a type parameter.
     *
     * @param <R> the result type
     * @param p the parameter
     * @param missing a parameter that does not exist
     * @return {@code null}
     * @exception IllegalArgumentException when {@code p} is negative
     */
    public <R> R m(int p) {
        return null;
    }
}
