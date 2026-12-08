// MODULE: main
// FILE: sample/A.kt
public abstract class Parent {
    internal open val internalProperty = 10
    internal open fun internalFun() {}
}

public class Child : Parent() {
    public override val internalProperty: Int
        get() = super.internalProperty
    public override fun internalFun() {
        super.internalFun()
    }
}
