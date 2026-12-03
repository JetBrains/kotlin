// MODULE: main
// FILE: sample/Base.java
package sample;

public interface Base {
    /**
     * Base doc.
     * @return base return
     */
    int m();
}

// FILE: sample/Impl.java
package sample;

public class Impl implements Base {
    /** Own doc. */
    public int m() { return 0; }
}

// FILE: sample/KotlinImpl.kt
package sample

class KotlinImpl : Base {
    /** Own KDoc. */
    override fun m(): Int = 0
}
