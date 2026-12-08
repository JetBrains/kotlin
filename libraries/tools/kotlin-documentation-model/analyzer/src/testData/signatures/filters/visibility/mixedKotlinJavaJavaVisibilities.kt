// VISIBILITIES: PUBLIC, PACKAGE_PROTECTED, PACKAGE_PRIVATE, PRIVATE
// MODULE: main
// FILE: sample/A.kt
package sample

open class A {
    private val privateProperty: Int = 1
    protected val protectedProperty: Int = 2
    internal val internalProperty: Int = 3
    val publicProperty: Int = 4
    open val propertyToOverride: Int = 5

    private fun privateFun(): Int = 6
    protected fun protectedFun(): Int = 7
    internal fun internalFun(): Int = 8
    fun publicFun(): Int = 9
    open fun funToOverride(): Int = 10
}

// FILE: sample/A.java
package sample;

public class AJava {
    private int privateField = 1;
    protected int protectedField = 2;
    int packagePrivateField = 3;
    public int publicField = 4;
    public int fieldToOverride = 5;

    private int privateMethod() { return 6; }
    protected int protectedMethod() { return 7; }
    int packagePrivateMethod() { return 8; }
    public int publicMethod() { return 9; }
    public int methodToOverride() { return 10; }
}

// FILE: sample/B.kt
package sample
class B : A() {
    override val propertyToOverride: Int = 11

    override fun funToOverride(): Int = 12
}

class BJava : AJava() {
    override val propertyToOverride: Int = 11

    override fun funToOverride(): Int = 12
}

// FILE: sample/B1.java
package sample;
public class B1 extentds A()

// FILE: sample/B2.java
package sample;
public class B2 extends AJava()

