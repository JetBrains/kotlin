// CLASS_TYPE_QUALIFICATION: SIMPLE
package test.pkg

fun <T> elvisLike(x: T, y: T & Any): T & Any = x ?: y

fun <T> typeArgument(list: List<T & Any>) {}
