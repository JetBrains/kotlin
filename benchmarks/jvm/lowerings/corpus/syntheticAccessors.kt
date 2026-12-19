package corpus

import corpus.other.JBase

// Synthetic accessors: private members reached from lambdas, nested classes and inline functions, super calls,
// protected members of Java classes, fields, hidden constructors, and constructors of classes of other files.

@JvmInline
value class Meters(val value: Int)

private var topLevelCounter = 0
private fun topLevel(x: Int): Int = x + 1

fun run3(block: () -> Unit) = block()
inline fun inlined(block: () -> Unit) = block()
inline fun crossInlined(crossinline block: () -> Unit) = run3 { block() }

open class Owner<T>(private val secret: T) {
    private var counter = 0
    private fun hidden(x: Int): Int = x + counter
    private fun <R : Comparable<R>> generic(value: R, other: T, flag: Boolean = true): R = value
    private fun <R> pick(value: R, other: R = value, all: List<R> = listOf(value, other)): R = all.last()
    private suspend fun suspended(): Int = 1
    private fun Meters.onMeters(other: Meters): Int = value + other.value
    protected open fun shown(): String = "shown"
    protected var guarded: Int = 0

    private companion object {
        private const val CONST = 1
        private var shared = 0
        private fun inCompanion(): Int = shared + CONST
        @JvmStatic
        private fun staticInCompanion(): Int = 2
    }

    fun fromLambdas(): Int {
        var result = 0
        run3 {
            result += hidden(1)
            counter++
            result += generic("a", secret).length
            result += pick("a", "bc", listOf("d")).length + pick(1)
            result += inCompanion() + staticInCompanion()
            shared++
            run3 { result += hidden(2) + Meters(1).onMeters(Meters(2)) }
        }
        inlined { result += hidden(3) }
        crossInlined { result += hidden(4); counter += 2 }
        return result
    }

    suspend fun fromSuspendLambda(block: suspend (suspend () -> Int) -> Int): Int = block { suspended() }

    inner class Inner {
        fun use(): Int = hidden(counter) + generic(1, secret) + inCompanion() + pick("a", "bc", listOf("d")).length + pick(1)
        fun set() {
            counter = 5
            guarded = 6
        }
    }

    class Nested {
        fun use(owner: Owner<String>): Int = owner.hidden(owner.counter) + owner.secret.length + topLevel(topLevelCounter)
        fun change(owner: Owner<String>) {
            owner.counter += 1
            topLevelCounter += 1
        }
    }

    fun anonymous(): Any = object {
        val x = hidden(7)
        fun y() = shown() + counter
    }

    internal inline fun internalInline(): Int = privateInlineHelper() + guarded
    private inline fun privateInlineHelper(): Int = hidden(8)
    private inline fun privateInlineOnlyHere(block: () -> Int): Int = block() + hidden(9)
    fun callsPrivateInline(): Int = privateInlineOnlyHere { hidden(10) } + Inner().let { privateInlineOnlyHere { 11 } }
}

class Derived : Owner<String>("s") {
    override fun shown(): String = "derived"

    fun superFromLambda(): String {
        var result = ""
        run3 { result = super.shown() + shown() }
        run3 { guarded++ }
        return result
    }

    inner class DeepInner {
        fun deep(): String = super@Derived.shown()
    }
}

class JavaUser : JBase() {
    fun fromLambda(): String {
        var result = ""
        run3 {
            result = protectedStatic() + protectedMember() + protectedStaticField + protectedField
            protectedStaticField = "x"
            protectedField = "y"
        }
        return result
    }

    companion object {
        fun inCompanion(): String = protectedStatic() + protectedStaticField
    }

    internal inline fun internalInline(): String = protectedStatic() + protectedMember()
}

class PrivateConstructor private constructor(val x: Int) {
    private constructor(x: Int, y: Int) : this(x + y)

    companion object {
        fun create(): PrivateConstructor = PrivateConstructor(1)
        fun createTwo(): PrivateConstructor = PrivateConstructor(1, 2)
        val factory: (Int) -> PrivateConstructor = { PrivateConstructor(it) }
    }

    class Nested {
        fun create() = PrivateConstructor(3)
    }
}

sealed class Sealed(val x: Int) {
    constructor(x: Int, y: Int) : this(x + y)
    protected constructor(s: String) : this(s.length)

    class A : Sealed(1)
    class B : Sealed(1, 2)
    object C : Sealed("c")
}

class SealedOutside : Sealed(5, 6)

class WithMeters(val distance: Meters) {
    constructor(a: Meters, b: Meters) : this(Meters(a.value + b.value))
    internal constructor(a: Meters, n: Long) : this(Meters(a.value + n.toInt()))
    private constructor(a: Meters, s: String) : this(Meters(a.value + s.length))

    fun copy(): WithMeters = WithMeters(distance)
    fun other(): WithMeters = WithMeters(distance, "s")
    fun third(): WithMeters = WithMeters(distance, distance)
    val reference: (Meters) -> WithMeters = ::WithMeters
}

open class WithMetersBase(val m: Meters, val name: String = "base")
class WithMetersDerived(m: Meters) : WithMetersBase(m) {
    constructor() : this(Meters(0))
}

annotation class Marker

class Annotated @Marker constructor(@Marker val m: Meters)

fun usesOtherFiles(): Int =
    LaterMeters(Meters(1)).m.value + LaterSealedUser().x + EarlierMeters(Meters(2)).m.value + Annotated(Meters(3)).m.value

enum class Kind(private val weight: Int) {
    Light(1) {
        override fun heavier(): Kind = Heavy
    },
    Heavy(2) {
        override fun heavier(): Kind = this
        fun lambda(): () -> Int = { ordinal }
    };

    abstract fun heavier(): Kind
    fun total(): Int = entries.sumOf { it.weight }
}

interface WithPrivate {
    private fun hidden(): Int = 1
    fun visible(): () -> Int = { hidden() }
    fun inDefault(): Int = hidden()

    companion object {
        private val secret = 2
        fun reveal(): () -> Int = { secret }
    }
}

object Singleton {
    private var state = 0
    private fun bump(): Int = ++state
    fun viaLambda(): () -> Int = { bump() + state }
    @JvmStatic
    private fun staticHidden(): Int = 3
    fun viaStatic(): () -> Int = { staticHidden() }
}
