// CLASS_TYPE_QUALIFICATION: FULLY_QUALIFIED
package test.pkg

class Any

fun <T> elvisLike(x: T, y: T & kotlin.Any): T & kotlin.Any = x ?: y

fun <T> (T & kotlin.Any).receiver() {}

fun <T> typeArgument(list: List<T & kotlin.Any>, shadowing: Any) {}

fun <T> functionType(function: (T & kotlin.Any) -> T & kotlin.Any) {}
