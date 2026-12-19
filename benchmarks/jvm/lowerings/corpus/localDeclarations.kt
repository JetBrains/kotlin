package corpus

// Local declarations: nested local functions and classes, captures of mutated variables, of receivers and of type parameters,
// local classes in initializers and in default arguments, constructors that delegate, inline lambdas, recursion.

fun nestedFunctions(a: Int, b: String): String {
    var counter = a
    val prefix = b + a
    fun level1(x: Int): String {
        counter += x
        fun level2(y: Int): String {
            counter += y
            fun level3(): String = "$prefix$counter$x$y"
            return level3() + level3()
        }
        return level2(x + 1) + level2(x + 2)
    }
    return level1(1) + level1(counter)
}

fun mutualRecursion(n: Int): Int {
    var calls = 0
    fun even(k: Int): Boolean {
        calls++
        fun odd(m: Int): Boolean = if (m == 0) false else even(m - 1)
        return if (k == 0) true else odd(k - 1)
    }
    fun factorial(k: Int): Int = if (k <= 1) 1 else k * factorial(k - 1)
    return if (even(n)) factorial(n) + calls else -calls
}

fun <T : Comparable<T>, R> capturedTypeParameters(items: List<T>, transform: (T) -> R): List<R> {
    fun largest(): T = items.max()
    fun <S : T> pick(candidate: S, other: T): T = if (candidate > other) candidate else other
    fun <S> pair(first: S, second: List<S> = listOf(first)): Pair<S, R> = first to transform(largest())
    class Holder<U>(val key: U, val value: T) {
        fun convert(): R = transform(value)
        fun <V> withExtra(extra: V): Triple<U, T, V> = Triple(key, value, extra)
    }
    val holder = Holder("key", pick(items.first(), largest()))
    return listOf(holder.convert(), pair(1).second, pair("s", listOf("t")).second, transform(holder.withExtra(1).second))
}

fun localClasses(seed: Int, text: String): String {
    var state = seed
    open class Base(val own: Int) {
        constructor() : this(seed)
        constructor(a: Int, b: Int) : this(a + b + state)

        val fromInitializer = state + own
        val lazyLike = { state + own }

        init {
            state++
        }

        open fun describe(): String = "$text$own$state"
    }

    class Derived(val extra: String) : Base(extra.length) {
        constructor(n: Int) : this(n.toString() + text)

        override fun describe(): String = super.describe() + extra + fromInitializer

        inner class Inner {
            fun read(): String = extra + text + state
        }

        fun nestedLocal(): String {
            class Deep(val z: Int) {
                fun all(): String = "$z$extra$text$state"
            }
            fun deepFunction(q: Int): String = Deep(q).all() + own
            return deepFunction(state)
        }
    }

    val anonymous = object : Base(3) {
        val more = text + state
        override fun describe(): String = more + Derived(state).describe()
    }
    return Base().describe() + Base(1, 2).describe() + Derived("d").Inner().read() + Derived(4).nestedLocal() +
            anonymous.describe() + anonymous.lazyLike()
}

class InitializerHolder(val base: Int) {
    val fromField: Any = object {
        val doubled = base * 2
        override fun toString(): String = "f$doubled"
    }

    val lambdaField: (Int) -> Int = { it + base }

    val fromFunctionInField: Int = run {
        fun local(k: Int): Int = k + base
        local(1) + local(2)
    }

    val text: String

    init {
        class InInit(val v: Int) {
            fun show(): String = "i$v$base"
        }
        fun inInit(v: Int): String = InInit(v).show()
        text = inInit(base) + fromField
    }

    constructor(a: Int, b: Int) : this(a + b) {
        class InConstructor {
            fun sum(): Int = a + b + base
        }
        check(InConstructor().sum() >= base)
    }

    var accessor: Int
        get() {
            fun compute(): Int = base + 1
            return compute()
        }
        set(value) {
            fun check(limit: Int): Boolean = value < limit + base
            check(check(Int.MAX_VALUE - base))
        }

    companion object {
        val shared: () -> String = {
            fun inCompanion(): String = "c"
            inCompanion()
        }
    }
}

enum class LocalInEnum(val render: () -> String) {
    FIRST({
        fun name(): String = "first"
        name()
    }),
    SECOND({ "second" }) {
        override fun extra(): String {
            class Extra {
                fun value(): String = name + ordinal
            }
            return Extra().value()
        }
    };

    open fun extra(): String = render()
}

fun withDefaults(
    x: Int,
    f: (Int) -> Int = {
        fun twice(v: Int): Int = v * 2
        twice(it) + x
    },
    o: Any = object {
        override fun toString(): String = "o$x"
    },
): String {
    fun localWithDefault(a: Int = x, b: Int = a + f(a), c: () -> Int = { a + b }): Int = a + b + c()
    return "${localWithDefault()}${localWithDefault(1)}${localWithDefault(1, 2)}$o"
}

fun String.receivers(other: String): String {
    fun plain(): String = this + other
    fun Int.extension(): String = this@receivers + this + other
    class UsesReceiver {
        fun read(): String = this@receivers + length
    }
    val lambda: String.() -> String = { this + this@receivers + length }
    return plain() + 1.extension() + UsesReceiver().read() + "l".lambda() + with(other) { this@receivers + this }
}

inline fun <reified T> inlineWithLocals(value: Any, crossinline onMiss: (Any) -> String): String {
    val checker = object {
        fun check(): String = if (value is T) "hit" else onMiss(value)
    }
    val lambda = { onMiss(value) + T::class.simpleName }
    return checker.check() + lambda()
}

private inline fun privateInline(block: () -> Int): Int {
    val local = object {
        val cached = 42
    }
    return block() + local.cached
}

internal inline fun internalInline(crossinline block: (Int) -> Int): () -> Int = { block(1) }

fun callsInline(n: Int): String {
    var mutated = n
    val list = listOf(1, 2, 3).map { item ->
        mutated += item
        val nested = listOf(item).filter { it + mutated > n }.map { inner -> { inner + item + mutated } }
        nested.sumOf { it() }
    }
    val result = inlineWithLocals<String>(n) { missed ->
        fun render(v: Any): String = "$v$mutated"
        render(missed)
    }
    return result + list + privateInline { mutated } + internalInline { it + mutated }()
}

fun callableReferences(base: Int): Int {
    fun add(x: Int): Int = x + base
    fun <T> identity(x: T): T = x
    class Wrapper(val v: Int) {
        fun plus(x: Int): Int = v + x + base
    }
    val reference = ::add
    val constructor = ::Wrapper
    val bound = Wrapper(1)::plus
    return listOf(1, 2).map(::add).sum() + reference(3) + constructor(4).v + bound(5) + identity(base)
}

suspend fun suspendLocals(x: Int): Int {
    var acc = x
    suspend fun step(k: Int): Int {
        acc += k
        return acc
    }
    val block: suspend (Int) -> Int = { step(it) + x }
    return step(1) + block(2)
}

fun returnsAndLoops(limit: Int): Int {
    var total = 0
    fun scan(from: Int): Int {
        for (i in from..limit) {
            if (i % 7 == 0) return i
            total += i
        }
        return -1
    }
    run {
        fun early(): Int {
            listOf(1, 2).forEach { if (it > limit) return it }
            return 0
        }
        total += early()
    }
    while (total < limit) {
        val step = { total += scan(total + 1).coerceAtLeast(1) }
        step()
    }
    return total
}

fun captureValueClasses(m: Meters, n: Meters?): Int {
    var changing = Meters(m.value + 1)
    fun read(): Int = m.value + (n?.value ?: 0) + changing.value
    val lambda = {
        changing = Meters(read())
        changing
    }
    class Keeps {
        val kept = m
        fun sum(): Int = kept.value + lambda().value
    }
    return Keeps().sum()
}

inline fun inlineCapturingValueClass(m: Meters, crossinline block: (Meters) -> Int): () -> Int {
    val shifted = Meters(m.value + 1)
    return { block(shifted) + block(m) }
}

fun String.inlineLambdaInExtension(times: Int): String =
    (1..times).joinToString { index ->
        fun decorated(): String = this + index
        decorated()
    }

val topLevelWithLocal: Int = run {
    var seen = 0
    fun bump(by: Int): Int {
        seen += by
        return seen
    }
    bump(1) + bump(2)
}

val topLevelObject: Any = object {
    val inner = object {
        fun deep(): String = "deep"
    }
    override fun toString(): String = inner.deep()
}

fun localDelegates(source: Map<String, Int>): Int {
    val fromMap by source
    val lazyValue by lazy {
        fun compute(): Int = fromMap + 1
        compute()
    }
    fun use(): Int = lazyValue + fromMap
    return use()
}

fun genericLocalClass(): String {
    fun <A, B : A> relate(a: A, b: B): List<A> {
        class Both(val first: A, val second: B) {
            fun list(): List<A> = listOf(first, second)
        }
        fun <C : List<A>> wrap(c: C): List<A> = c + a
        return wrap(Both(a, b).list())
    }
    return relate<CharSequence, String>("a", "b").joinToString()
}

fun useLocalDeclarations(): String =
    nestedFunctions(1, "p") + mutualRecursion(4) + capturedTypeParameters(listOf(1, 2)) { it.toString() } +
            localClasses(1, "t") + InitializerHolder(1, 2).text + InitializerHolder(3).accessor + InitializerHolder.shared() +
            LocalInEnum.FIRST.extra() + LocalInEnum.SECOND.extra() + withDefaults(1) + "r".receivers("o") + callsInline(2) +
            callableReferences(1) + returnsAndLoops(20) + captureValueClasses(Meters(1), null) +
            inlineCapturingValueClass(Meters(1)) { it.value }() + "e".inlineLambdaInExtension(2) + topLevelWithLocal +
            topLevelObject + localDelegates(mapOf("fromMap" to 1)) + genericLocalClass()
