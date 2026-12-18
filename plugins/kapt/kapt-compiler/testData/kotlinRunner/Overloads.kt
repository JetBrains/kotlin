// WITH_STDLIB

package test

internal annotation class MyAnnotation

@MyAnnotation
internal class State @JvmOverloads constructor(
        val someInt: Int,
        val someLong: Long,
        val someString: String = ""
)

internal open class Base {
    open fun <T : Number> f(t: T) {}
}

internal class Derived : Base() {
    fun <T : CharSequence> f(t: T) {}
}

internal interface I1 {
    fun m(): Any
}

internal interface I2 : I1 {
    override fun m(): String
}

internal abstract class B : I2

internal abstract class C : B(), I1

internal interface I3 {
    fun m(): Any
}

internal interface F : I1, I3

internal abstract class Comparing : Comparator<String>
