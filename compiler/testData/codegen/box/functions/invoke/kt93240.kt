// KT-93240 Consider relaxing `TYPE_ARGUMENTS_NOT_ALLOWED`: "Type arguments are not allowed on implicit invoke call"
import kotlin.reflect.KClass

class TypeChecker<K: Any>(val klass: KClass<K>) {
    inline operator fun <reified T> invoke(x: Any): Boolean = x is T
    @JvmName("invokeWithNoType")
    operator fun invoke(x: Any): Boolean = klass.isInstance(x)
}

class Container<A>(val element: A)

inline val <reified A: Any> Container<A>.checker: TypeChecker<A>
    get() = TypeChecker(A::class)

fun box(): String {
    val container = Container("str")

    if (!container.checker<Int>(42)) return "42 must be an Int"
    if (container.checker<String>(42)) return "42 must not be a String"
    if (!container.checker<String>("hello")) return """"hello" must be a String"""
    if (container.checker(42)) return "42 must not be a String"
    if (!container.checker("hello")) return """"hello" must be a String"""

    return "OK"
}
