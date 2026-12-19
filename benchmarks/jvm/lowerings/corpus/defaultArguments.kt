package corpus

// Default argument stubs: defaults that read other parameters, lambdas and classes in defaults, constructors, overrides
// and fake overrides of functions with defaults in this and in other files, more than 32 parameters, and receivers.

fun plain(a: Int, b: Int = a, c: Int = a + b, d: String = "d$c"): String = "$a$b$c$d"

fun forward(f1: () -> String = { "OK" }, f2: () -> String = { f1() + "2" }): String = f2()

fun withLambda(x: Int = 1, block: (Int) -> Int = { it + x }): Int = block(x)

fun withObject(x: Any = object {
    val y = 1
    override fun toString(): String = "o$y"
}): String = x.toString()

fun <T : Comparable<T>> generic(value: T, other: T = value, list: List<T> = listOf(value, other)): T = list.max()

inline fun <reified T> reified(value: Any?, default: T? = value as? T): T? = default

fun String.extension(suffix: String = this + "!", times: Int = length): String = suffix.repeat(times)

fun varargs(vararg items: String, separator: String = ",", prefix: String = items.size.toString()): String =
    prefix + items.joinToString(separator)

suspend fun suspended(x: Int = 1, y: Int = x * 2): Int = x + y

private fun hiddenDefault(x: Int = 1): Int = x

internal fun internalDefault(x: Meters = Meters(1), y: Meters? = null): Int = x.value + (y?.value ?: 0)

fun usesDefaults(): String =
    plain(1) + plain(1, 2) + plain(1, d = "x") + forward() + forward(f2 = { "f2" }) + withLambda() + withObject() +
            generic(1) + reified<String>("s") + "s".extension() + varargs("a", "b") + hiddenDefault() + internalDefault() +
            many() + many(p33 = 1) + laterDefault() + LaterDefaults().member()

fun many(
    p0: Int = 0, p1: Int = 1, p2: Int = 2, p3: Int = 3, p4: Int = 4, p5: Int = 5, p6: Int = 6, p7: Int = 7,
    p8: Int = 8, p9: Int = 9, p10: Int = 10, p11: Int = 11, p12: Int = 12, p13: Int = 13, p14: Int = 14, p15: Int = 15,
    p16: Int = 16, p17: Int = 17, p18: Int = 18, p19: Int = 19, p20: Int = 20, p21: Int = 21, p22: Int = 22, p23: Int = 23,
    p24: Int = 24, p25: Int = 25, p26: Int = 26, p27: Int = 27, p28: Int = 28, p29: Int = 29, p30: Int = 30, p31: Int = 31,
    p32: Int = p0 + p31, p33: Int = p32 + 1, required: Int = p33,
): Int = p0 + p32 + p33 + required

open class Defaults(val a: Int = 1, val b: String = "b$a", private val c: Meters = Meters(a)) {
    constructor(x: Long, y: Int = x.toInt()) : this(y)

    open fun member(x: Int = a, y: String = b + x): String = y
    open fun other(flag: Boolean = true): Boolean = flag
    fun final(x: Int = c.value): Int = x
    open val property: Int get() = member().length

    inner class Inner(val z: Int = a) {
        fun inner(w: Int = z + a): Int = w
    }

    class Nested(val n: Int = 2) {
        fun nested(m: Int = n): Int = m
    }

    companion object {
        fun inCompanion(x: Int = 3): Int = x
        @JvmStatic
        fun static(x: Int = 4, y: Int = x): Int = x + y
    }

    fun local(): Int {
        fun localDefault(x: Int = a, y: Int = x + 1): Int = x + y
        class LocalClass(val l: Int = a) {
            fun inLocal(k: Int = l): Int = k
        }
        return localDefault() + LocalClass().inLocal() + run { localDefault(y = 2) }
    }
}

open class Overriding : Defaults(2) {
    override fun member(x: Int, y: String): String = super.member(x, y) + member(y = "z")
    fun callsSuper(): Boolean = super.other(false) && other()
}

class FakeOverriding : Overriding() {
    override fun other(flag: Boolean): Boolean = !flag
}

interface WithDefaults {
    fun abstractDefault(x: Int = 1): Int
    fun implemented(x: Int = 2, y: Int = x): Int = x + y
}

class Implementation : WithDefaults {
    override fun abstractDefault(x: Int): Int = x
}

class Delegating(private val delegate: WithDefaults) : WithDefaults by delegate

object DefaultsObject : WithDefaults {
    override fun abstractDefault(x: Int): Int = -x
    @JvmStatic
    fun staticInObject(x: Int = 5): Int = x
    fun call(): Int = abstractDefault() + implemented() + staticInObject()
}

enum class WithDefaultConstructor(val weight: Int = 1, val label: String = "l$weight") {
    A, B(2), C(3, "c");

    fun scaled(by: Int = weight): Int = weight * by
}

annotation class WithDefaultValues(val value: Int = 1, val name: String = "n")

@WithDefaultValues
class Annotated2

@JvmInline
value class MetersWithDefaults(val value: Int) {
    fun plus(other: MetersWithDefaults = this, times: Int = 1): MetersWithDefaults = MetersWithDefaults(value + other.value * times)
}

class EarlierOverride : LaterDefaults() {
    override fun member(x: Int, y: Int): Int = x - y
}

fun callsMembers(d: Defaults, o: Overriding, f: FakeOverriding, i: WithDefaults, e: EarlierOverride): String =
    d.member() + o.member(1) + f.other() + f.member() + i.abstractDefault() + i.implemented(y = 3) + e.member() +
            Defaults().a + Defaults(1L).b + Defaults.inCompanion() + Defaults.static() + d.Inner().inner() + Defaults.Nested().nested() +
            WithDefaultConstructor.A.scaled() + MetersWithDefaults(1).plus().value + Delegating(i).implemented()
