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

// FILE: sample/Middle.java
package sample;

public abstract class Middle implements Base {
    public int m() { return 0; }
}

// FILE: sample/Impl.java
package sample;

public class Impl extends Middle {
    public int m() { return 1; }
}

// FILE: sample/KotlinImpl.kt
package sample

class KotlinImpl : Middle() {
    override fun m(): Int = 1
}
