// VISIBILITIES: PUBLIC, PROTECTED, INTERNAL, PRIVATE
// MODULE: common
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

// MODULE: main()()(common)
// FILE: sample/Test.kt
package sample

open class B : A() {
    override val propertyToOverride: Int = 11

    override fun funToOverride(): Int = 12

    internal val internalPropertyInTheSameModule: Int = 13
}
class C : B()
