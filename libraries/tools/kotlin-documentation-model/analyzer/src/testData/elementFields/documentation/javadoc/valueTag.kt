// MODULE: main
// FILE: sample/Other.java
package sample;

public interface Other {
    String EXTERNAL = "<ext>";
}

// FILE: sample/Test.java
package sample;

/**
 * {@value #CONST}, {@value %08x #CONST}, {@value %d Test#CONST}.
 * {@value #STRING}, {@value #CHAR}, {@value #BOOLEAN}, {@value #EXPRESSION}, {@value Other#EXTERNAL}.
 */
public class Test {
    /** The constant {@value} or {@value %x}, quoted: {@value "0x%04x"}, {@value "%d items"}. */
    public static final int CONST = 42;
    public static final String STRING = "string";
    public static final char CHAR = ':';
    public static final boolean BOOLEAN = true;
    public static final long EXPRESSION = CONST + 2L;
}
