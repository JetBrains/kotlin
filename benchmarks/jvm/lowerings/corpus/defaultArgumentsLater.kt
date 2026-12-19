package corpus

open class LaterDefaults {
    open fun member(x: Int = 1, y: Int = x + 1): Int = x + y
}

class LaterOverride : Defaults() {
    override fun member(x: Int, y: String): String = y + x
    fun call(): String = member() + other()
}

class LaterImplementation : WithDefaults {
    override fun abstractDefault(x: Int): Int = x + 1
    override fun implemented(x: Int, y: Int): Int = x * y
}

fun laterDefault(x: Int = plain(1).length, y: () -> Int = { x }): Int = y()

fun laterCalls(): Int = many(p1 = 5) + LaterImplementation().implemented() + forward().length
