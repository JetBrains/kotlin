// MODULE: main
// FILE: sample/A.kt
internal interface Parent {
    open val internalProperty = 10
    open fun internalFun() {}
}

public class Child : Parent {
    override val internalProperty: Int
        get() = super.internalProperty
    override fun internalFun() {
        super.internalFun()
    }
}
