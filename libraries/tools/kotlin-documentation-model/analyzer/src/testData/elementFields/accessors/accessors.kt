// MODULE: main
// FILE: sample/Declarations.kt
package sample

open class Accessors {
    var privateSetter: Int = 0
        private set

    var protectedSetter: Int = 0
        protected set

    internal var internalSetter: Int = 0
        private set

    var inlineSetter: Int
        get() = 1
        inline set(value) {}

    var externalGetter: Int
        external get
        set(value) {}

    // When all accessors are `inline`/`external`, the whole property is, and its accessors are default ones.
    val inlineGetter: Int
        inline get() = 1

    val externalOnlyGetter: Int
        external get

    // Accessors that differ only by their body are default ones.
    var bodyOnly: Int = 0
        get() = field
        set(value) { field = value }

    var plain: Int = 0
}

// FILE: sample/JavaBean.java
package sample;

public class JavaBean {
    private String name;
    private int readOnly;

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public int getReadOnly() { return readOnly; }
}
