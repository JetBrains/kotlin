// MODULE: main
// FILE: sample/I.java
package sample;

public interface I {
    /** Interface doc. */
    void m();
}

// FILE: sample/S.java
package sample;

public class S {
    /** Super class doc. */
    public void m() {}
}

// FILE: sample/Impl.java
package sample;

public class Impl extends S implements I {
    public void m() {}
}

// FILE: sample/KotlinImpl.kt
package sample

class KotlinImpl : S(), I {
    override fun m() {}
}
