// WITH_STDLIB

inline value class Z(val x: Int)

@JvmOverloads
fun testTopLevelFunction(x: Int = 0): Z = Z(x)