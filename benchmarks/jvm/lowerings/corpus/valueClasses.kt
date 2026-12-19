@file:OptIn(ExperimentalStdlibApi::class)

package corpus

// Value classes: generic, nullable and nested underlying types, interfaces and overrides in this and in a later file,
// default arguments, init blocks, secondary constructors, equality, suspend functions, lambdas, callable references,
// exposed boxed variants, unsigned types.

interface Measured {
    val amount: Int
    fun scaled(by: Int): Measured
    fun describe(): String = "measured $amount"
}

interface Converter<T> {
    fun convert(value: T): T
    fun convertNullable(value: T?): T? = value
}

@JvmInline
value class Feet(override val amount: Int) : Measured {
    constructor(text: String) : this(text.length) {
        check(amount >= 0) { "negative" }
    }

    constructor(a: Int, b: Int) : this(a + b) {
        if (a == 0) return
        val local = { amount + b }
        fun inConstructor(n: Name, f: Feet?): Int = n.text.length + a + (f?.amount ?: 0)
        check(local() >= b && inConstructor(Name("c"), null) >= 0)
    }

    init {
        require(amount > -1000) { "too small: $amount" }
    }

    init {
        val doubled = amount * 2
        fun check(v: Int): Boolean = v >= amount * 2
        fun inInit(n: Name, m: Maybe): Int = n.text.length + amount + (m.text?.length ?: 0)
        require(check(doubled) && inInit(Name("i"), Maybe(null)) >= 0)
    }

    val inches: Int get() = amount * 12
    var mutable: Int
        get() = amount
        set(value) {
            check(value == amount)
        }

    override fun scaled(by: Int): Feet = Feet(amount * by)
    fun plus(other: Feet, extra: Feet? = null, factor: Int = 1): Feet = Feet((amount + other.amount + (extra?.amount ?: 0)) * factor)
    operator fun compareTo(other: Feet): Int = amount.compareTo(other.amount)
    fun <T> withGeneric(value: T, block: (Feet, T) -> String): String = block(this, value)
    suspend fun suspended(other: Feet): Feet = plus(other)
    inline fun <reified T> inlined(value: Any?, orElse: (Feet) -> T): T = if (value is T) value else orElse(this)
    override fun toString(): String = "$amount ft"

    companion object {
        val ZERO = Feet(0)
        const val LIMIT = 10

        @JvmStatic
        fun of(amount: Int): Feet = Feet(amount)
        fun parse(text: String, default: Feet = ZERO): Feet = text.toIntOrNull()?.let(::Feet) ?: default
    }
}

@JvmInline
value class Name(val text: String) : Comparable<Name> {
    override fun compareTo(other: Name): Int = text.compareTo(other.text)
    fun isEmpty(): Boolean = text.isEmpty()
}

@JvmInline
value class Maybe(val text: String?) {
    fun orElse(other: Maybe): Maybe = if (text == null) other else this
}

@JvmInline
value class Boxed<T>(val content: T) {
    fun <R> map(transform: (T) -> R): Boxed<R> = Boxed(transform(content))
    fun same(other: Boxed<T>): Boolean = this == other
}

@JvmInline
value class ListBox<T : Comparable<T>>(val items: List<T>) {
    constructor(vararg items: T) : this(items.toList())

    fun largest(): T = items.max()
    fun withItem(item: T, at: Int = items.size): ListBox<T> = ListBox(items.take(at) + item + items.drop(at))
}

@JvmInline
value class Outer(val inner: Feet) {
    val amount: Int get() = inner.amount
    fun unwrap(): Feet = inner
    fun rewrap(transform: (Feet) -> Feet = { it }): Outer = Outer(transform(inner))
}

@JvmInline
value class OuterNullable(val inner: Feet?) {
    fun orZero(): Feet = inner ?: Feet.ZERO
}

@JvmInline
value class Identifier(val raw: ULong) {
    fun next(): Identifier = Identifier(raw + 1u)
    fun mix(vararg others: UInt): UInt = others.fold(raw.toUInt()) { a, b -> a xor b }
}

@JvmInline
value class FeetConverter(val factor: Int) : Converter<Feet> {
    override fun convert(value: Feet): Feet = Feet(value.amount * factor)
}

class Plain(val feet: Feet, val name: Name?, var box: Boxed<String> = Boxed("b")) : Measured {
    constructor(amount: Int, label: String) : this(Feet(amount), Name(label))

    override val amount: Int get() = feet.amount
    override fun scaled(by: Int): Measured = Plain(feet.scaled(by), name)

    var counter: Feet = Feet.ZERO
    val lazyFeet: Feet by lazy { feet.plus(counter) }

    fun take(f: Feet, n: Name = Name("n"), m: Maybe = Maybe(null), o: Outer? = null): String = "$f$n$m$o"
    fun give(): Feet = feet
    fun giveNullable(): Feet? = if (amount > 0) feet else null
    fun giveBox(): Boxed<Feet> = Boxed(feet)
    fun String.extended(by: Feet): Feet = Feet(length + by.amount)
    fun Feet.receiver(other: Name): String = "$this$other"
    fun callExtensions(): String = "x".extended(feet).toString() + feet.receiver(Name("r"))
    suspend fun suspendTake(f: Feet): Feet = f.suspended(feet)
    inline fun inlineTake(f: Feet, block: (Feet) -> Feet): Feet = block(f)
    fun withLambda(block: (Feet, Name?) -> Feet = { f, _ -> f }): Feet = block(feet, name)
    fun returnsNothing(f: Feet): Nothing = throw IllegalStateException(f.toString())
    @JvmName("renamed")
    fun withJvmName(f: Feet): Int = f.amount
    fun unsigned(a: UInt, b: ULong = 2u, vararg rest: UInt): ULong = a + b + rest.sum()
    fun result(r: Result<Feet>, nullable: Result<Feet>? = null): Feet = r.getOrElse { nullable?.getOrNull() ?: feet }

    companion object {
        fun create(f: Feet = Feet(1)): Plain = Plain(f, null)

        @JvmStatic
        fun static(f: Feet): Int = f.amount
    }
}

abstract class AbstractTaker<T> {
    abstract fun take(value: T): String
    open fun takeFeet(feet: Feet): String = "base$feet"
    open fun give(): Feet = Feet.ZERO
    open fun giveAny(): Any = Feet.ZERO
}

class FeetTaker : AbstractTaker<Feet>() {
    override fun take(value: Feet): String = "taken$value"
    override fun takeFeet(feet: Feet): String = "derived$feet"
    override fun give(): Feet = Feet(5)
    override fun giveAny(): Feet = Feet(6)
}

fun interface FeetAction {
    fun act(feet: Feet): Feet
}

fun interface GenericAction<T> {
    fun act(value: T): T
}

enum class Sized(val size: Feet, val label: Name = Name("default")) {
    SMALL(Feet(1)),
    LARGE(Feet(10), Name("large")) {
        override fun grown(by: Feet): Feet = Feet(size.amount + by.amount * 2)
    };

    open fun grown(by: Feet): Feet = size.plus(by)
}

object Registry {
    var current: Feet = Feet(3)
    val names = mutableListOf<Name>()
    fun register(name: Name, size: Feet = current): Int {
        names += name
        return size.amount
    }
}

class Exposed @JvmExposeBoxed constructor(val feet: Feet, val label: String = "l") {
    @JvmExposeBoxed
    fun exposedMember(other: Feet): Feet = feet.plus(other)

    @JvmExposeBoxed("renamedExposed")
    fun exposedRenamed(name: Name): Name = name

    fun notExposed(other: Feet): Feet = other

    companion object {
        @JvmStatic
        @JvmExposeBoxed
        fun exposedStatic(f: Feet): Feet = f
    }
}

@JvmExposeBoxed
@JvmInline
value class ExposedValue(val value: Int) {
    constructor(text: String) : this(text.length)

    fun add(other: ExposedValue): ExposedValue = ExposedValue(value + other.value)
    val doubled: ExposedValue get() = ExposedValue(value * 2)

    companion object {
        fun make(v: Int = 1): ExposedValue = ExposedValue(v)
    }
}

@JvmExposeBoxed
fun exposedTopLevel(a: Feet, b: Name = Name("x")): Feet = Feet(a.amount + b.text.length)

@JvmExposeBoxed
fun exposedWithDeclarations(
    a: Feet,
    transform: (Feet) -> Feet = { it.scaled(2) },
    other: Any = object {
        val kept = Name("kept")
        override fun toString(): String = kept.text + listOf(a).map { it.amount }
    },
    c: Feet = transform(a),
): Feet = transform(a).plus(c, factor = other.toString().length)

@JvmExposeBoxed
fun exposedUnsigned(vararg values: UInt): UInt = values.sum()

fun topLevelValues(f: Feet, n: Name?, b: Boxed<Int>, o: Outer): String = "$f$n$b$o"

fun Feet.extension(other: Feet = this): Feet = plus(other)

val Feet.doubled: Feet get() = Feet(amount * 2)

var globalFeet: Feet = Feet(1)
    set(value) {
        field = value.plus(Feet(1))
    }

fun equalities(a: Feet, b: Feet, c: Feet?, d: Feet?, any: Any, n: Name, m: Name?, box: Boxed<String>, o: Outer, u: UInt, v: UInt?): List<Boolean> =
    listOf(
        a == b, a != b, a == c, c == a, c == d, a == any, any == a, a.equals(b), a.equals(any), c?.equals(a) == true,
        n == m, m == n, n.equals(m), box == Boxed("x"), box.same(box), o == Outer(a), o.inner == a, u == 1u, u == v, v == u,
        a.hashCode() == b.hashCode(), a.toString() == "1 ft", Maybe(null) == Maybe("x"), OuterNullable(c) == OuterNullable(d),
        Identifier(1u) == Identifier(1u).next(), a.compareTo(b) > 0, a > b, n < Name("z"),
    )

fun lambdasAndReferences(f: Feet, list: List<Feet>): String {
    val constructor: (Int) -> Feet = ::Feet
    val member = Feet::plus
    val bound = f::scaled
    val property = Feet::inches
    val boundProperty = f::amount
    val lambda: (Feet) -> Name = { Name(it.toString()) }
    val nullable: (Feet?) -> Feet? = { it?.scaled(2) }
    val action = FeetAction { it.plus(f) }
    val generic = GenericAction<Feet> { it.plus(f) }
    val sam = Comparator<Feet> { x, y -> x.compareTo(y) }
    fun local(x: Feet, y: Name = Name("y")): Outer = Outer(x.plus(Feet(y.text.length)))
    class LocalHolder(val held: Feet) {
        fun grow(by: Feet = held): Feet = held.plus(by)
    }
    val sorted = list.sortedWith(sam).map { it.scaled(2) }.filter { it > f }.maxByOrNull { it.amount }
    var changing = f
    for (item in list) {
        changing = changing.plus(item)
    }
    val anonymous = object : Measured {
        override val amount: Int get() = changing.amount
        override fun scaled(by: Int): Measured = f.scaled(by)
    }
    return "${constructor(1)}${member(f, f, null, 1)}${bound(2)}${property(f)}${boundProperty()}${lambda(f)}${nullable(null)}" +
            "${action.act(f)}${generic.act(f)}${local(f)}${LocalHolder(f).grow()}$sorted$changing${anonymous.describe()}"
}

suspend fun suspendFunctions(f: Feet, plain: Plain): Feet {
    val first = f.suspended(f)
    val block: suspend (Feet) -> Feet = { plain.suspendTake(it) }
    return block(first).plus(f)
}

fun <T : Measured> generics(value: T, feet: Feet, box: Boxed<T>, list: ListBox<String>): String {
    val scaled = value.scaled(2)
    val mapped = box.map { it.amount }.map { Feet(it) }
    val converted = FeetConverter(2).convert(feet)
    val nullable = FeetConverter(2).convertNullable(null)
    val converter: Converter<Feet> = FeetConverter(3)
    return "$scaled$mapped$converted$nullable${converter.convert(feet)}${list.largest()}${list.withItem("i").items}${ListBox(1, 2).largest()}"
}

fun whenAndTry(f: Feet?, n: Name): Feet {
    val chosen = when {
        f == null -> Feet.ZERO
        f == Feet(1) -> f.scaled(2)
        n.isEmpty() -> Feet(n.text)
        else -> try {
            Feet(1, 2)
        } catch (e: IllegalStateException) {
            Feet.parse("x")
        } finally {
            globalFeet = Feet(0)
        }
    }
    val (first, second) = Pair(chosen, f)
    return first.plus(second ?: chosen, extra = f)
}

fun useValueClasses(plain: Plain): String {
    val feet = Feet(2)
    Registry.current = feet.extension()
    return plain.take(feet) + plain.give() + plain.giveNullable() + plain.giveBox() + plain.callExtensions() + plain.withLambda() +
            plain.withJvmName(feet) + plain.unsigned(1u) + plain.unsigned(1u, 2u, 3u, 4u) + plain.result(Result.success(feet)) +
            Plain.create() + Plain.static(feet) + FeetTaker().take(feet) + FeetTaker().takeFeet(feet) + FeetTaker().give() +
            FeetTaker().giveAny() + Sized.LARGE.grown(feet) + Sized.SMALL.label + Registry.register(Name("n")) +
            Exposed(feet).exposedMember(feet) + Exposed(feet).exposedRenamed(Name("e")) + Exposed.exposedStatic(feet) +
            ExposedValue("ev").add(ExposedValue.make()).doubled + exposedTopLevel(feet) + exposedWithDeclarations(feet) + exposedUnsigned(1u, 2u) +
            topLevelValues(feet, null, Boxed(1), Outer(feet)) + feet.doubled + globalFeet + equalities(feet, feet, null, feet, feet, Name("n"), null, Boxed("x"), Outer(feet), 1u, null) +
            lambdasAndReferences(feet, listOf(feet)) + generics(feet, feet, Boxed(feet), ListBox(listOf("a"))) + whenAndTry(feet, Name("")) +
            feet.inlined<String>("s") { it.toString() } + plain.inlineTake(feet) { it.scaled(3) } + Identifier(1u).mix(2u, 3u) +
            Outer(feet).rewrap().unwrap() + OuterNullable(null).orZero() + Maybe(null).orElse(Maybe("m")) +
            laterValueClasses(feet, Name("later"))
}
