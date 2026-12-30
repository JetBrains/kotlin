// KIND: STANDALONE
// MODULE: main
// FILE: main.kt

fun <T> foo(param1: T, param2: T?): T = TODO()

inline fun <T> bar(param1: T?, param2: T): T = TODO()

// A producer interface (covariant)
interface Producer<out T> {
    fun produce(): T
}

// A consumer interface (contravariant)
interface Consumer<in T> {
    fun consume(item: T)
}

// An example producer class
open class StringProducer : Producer<String> {
    override fun produce(): String = "Hello"
}

// An example consumer class
class AnyConsumer : Consumer<Any> {
    override fun consume(item: Any) {
        println("Consumed: $item")
    }
}

class Pair<K, V>(val first: K, val second: V)

fun <K, V> createMap(pairs: List<Pair<K, V>>): Map<K, V> {
    return pairs.associate { it.first to it.second }
}

interface Processor<T, R> {
    fun process(input: T): R
}

class IdentityProcessor<T> : Processor<T, T> {
    override fun process(input: T): T = input
}

fun <T> List<T>.customFilter(predicate: (T) -> Boolean): List<T> {
    return this.filter(predicate)
}

interface ConsumerProducer<T> : Consumer<T>, Producer<T>

class CPImpl: StringProducer(), ConsumerProducer<String> {
    override fun consume(item: String) {
        println("Consumed: $item")
    }
}

interface A <T> {
    val foo: T
}

fun <T> A(): A<T> = TODO()

interface B <T> {
    val foo: T
}

interface AFactory<T : A<Unit>> {
    fun create(): T
}

class Demo: A<Int>, B<Int?> {
    override val foo = 5
}

abstract class Box<T>(val t: T)
class DefaultBox<T>(t: T): Box<T>(t)
class TripleBox: Box<Box<Box<Int>>>(DefaultBox(DefaultBox(5)))
class FunctionalBox: Box<()->Unit>( {} )

class GenericWithComparableUpperBound<T: Comparable<T>>(val t: T)

// Minimal repro for KT-79105: having Array<T> in the API surface must not crash Swift export.

class ArrayBox() {
    val ints: Array<Int> = emptyArray()
}

class Holder<T>(val xs: Array<T>) {
    fun headOrNull(): T? = if (xs.isNotEmpty()) xs[0] else null
}

class HolderConstrained<T: Any>(val xs: Array<T>)

val Holder<String>.extProp: Int get() = TODO()

val bar: Holder<String> get() = TODO()

var baz: Holder<String>
    get() = TODO()
    set(value) = TODO()

// Make sure arrays appear in both public signatures and bodies.
fun takeAndReturn(a: Array<String>): Array<String> = a

typealias BoxFun<T> = () -> Box<T>

fun returnBoxFun(): BoxFun<String> = TODO()

typealias BoxFunIn<T> = (Box<T>) -> Int

fun returnBoxFunIn(): BoxFunIn<String> = TODO() // unsupported input generic

fun takeBox(box: Box<String>): Unit = TODO() // unsupported input generic

fun takeBoxUpperBound(box: Box<Any?>): Unit = TODO()

fun takeBoxStarProjection(box: Box<*>): Unit = TODO()

fun takeBoxClosure(box: () -> Box<String>): Unit = TODO() // unsupported input generic

fun takeBoxUpperBoundClosure(box: () -> Box<Any?>): Unit = TODO()

// Kotlin calls these closures with its own Box<String>, so the boxes go from Kotlin to Swift

fun produceBox(box: (Box<String>) -> Unit): Unit = TODO()

fun produceExtBox(box: Box<String>.() -> Unit): Unit = TODO()

fun produceCtxBox(box: context(Box<String>) () -> Unit): Unit = TODO()

fun produceBoxUpperBound(box: (Box<Any?>) -> Unit): Unit = TODO()

fun produceBoxStar(box: (Box<*>) -> Unit): Unit = TODO()

typealias BFun = (B<*>) -> Unit

fun returnBFun(): BFun = TODO()

class MultipleUpperBounds<T> where T : Producer<String>, T : Consumer<String>

fun <A, B: A> returnGenericConstraintToGeneric(arg1: A, arg2: B): A = TODO()

fun <A, B : Box<A>> returnSomeBoxForArg(arg: A): B = TODO()

interface Foo

abstract class Bar<A : Foo, B : A>

// Mutable collections are exported as erased protocols, so their type arguments can't be proven from Swift (KT-92013)

fun takeMutableList(list: MutableList<String>): Unit = TODO() // unsupported input generic

fun takeMutableListUpperBound(list: MutableList<Any?>): Unit = TODO()

fun takeMutableListStarProjection(list: MutableList<*>): Unit = TODO()

fun returnMutableList(): MutableList<String> = TODO()

fun takeMutableMapOfMutableLists(map: MutableMap<String, MutableList<String>>): Unit = TODO() // unsupported input generic

fun <T, K, M : MutableMap<in K, MutableList<T>>> groupByTo(destination: M, keySelector: (T) -> K): M = TODO() // unsupported input generic

fun takeMutableMapWithInKey(map: MutableMap<in String, Any?>): Unit = TODO() // unsupported input generic: Kotlin can put String keys into any map from Swift

// Immutable collections are bridged to Swift collections, so only their elements are checked

fun takeListOfStrings(list: List<String>): Unit = TODO()

fun takeListOfBoxes(list: List<Box<String>>): Unit = TODO() // unsupported input generic

fun takeMapOfMutableLists(map: Map<String, MutableList<String>>): Unit = TODO() // unsupported input generic

// Typealiases are exported with their type parameters replaced by their bounds, so their use-site type arguments are erased

typealias ListAlias<T> = List<T>

fun takeListAlias(list: ListAlias<String>): Unit = TODO() // unsupported input generic

fun takeListAliasUpperBound(list: ListAlias<Any?>): Unit = TODO()

fun returnListAlias(): ListAlias<String> = TODO()

typealias RetList<T> = () -> List<T>

fun takeRetList(f: () -> List<String>): Unit = TODO()

fun takeRetListAlias(f: RetList<String>): Unit = TODO() // unsupported input generic

fun returnRetListAlias(): RetList<String> = TODO()

typealias TakeList<T> = (List<T>) -> Unit

fun returnTakeList(): (List<String>) -> Unit = TODO()

fun returnTakeListAlias(): TakeList<String> = TODO() // unsupported input generic

class SimpleClass

fun takeTakeListAlias(f: TakeList<SimpleClass>): Unit = TODO()

// Each function type flips the direction of its parameters

fun produceBoxToCallback(f: ((Box<String>) -> Unit) -> Unit): Unit = TODO() // unsupported input generic: Swift calls the inner callback with any Box

fun returnProduceBoxToCallback(): ((Box<String>) -> Unit) -> Unit = TODO()

// Declaration-site variance doesn't matter: a Consumer from Swift is a Consumer<X> for an unknown X, not a Consumer<Any?>

fun takeConsumer(consumer: Consumer<String>): Unit = TODO() // unsupported input generic

fun takeConsumerUpperBound(consumer: Consumer<Any?>): Unit = TODO()

fun takeComparable(comparable: Comparable<String>): Unit = TODO() // unsupported input generic

typealias ComparableAlias<T> = Comparable<T>

fun takeComparableAlias(comparable: ComparableAlias<String>): Unit = TODO() // unsupported input generic

fun takeOutProjectedBox(box: Box<out String>): Unit = TODO() // unsupported input generic

// Swift can override members of interfaces and open classes, and then Kotlin passes its arguments to the Swift override

interface Registry {
    fun register(callback: (Box<String>) -> Unit) // unsupported input generic: a Swift override can call the callback with any Box

    fun registerUpperBound(callback: (Box<Any?>) -> Unit)

    var callback: (Box<String>) -> Unit // unsupported input generic: Swift calls the closure with any Box, so neither the property nor its setter is exported

    var callbackUpperBound: (Box<Any?>) -> Unit
}

open class OpenRegistry {
    open fun register(callback: (Box<String>) -> Unit): Unit = TODO() // unsupported input generic

    fun registerFinal(callback: (Box<String>) -> Unit): Unit = TODO()

    open var callback: (Box<String>) -> Unit = {} // unsupported input generic
}

interface BoxSource {
    fun box(): Box<String> // known gap: a Swift override can return any Box
}

// MODULE: f_bounded_type
// EXPORT_TO_SWIFT
// FILE: f_bounded_type.kt

interface MyComparable<T> {
    fun compareTo(other: T): Int
}

open class SelfReferencing<T : SelfReferencing<T>>: MyComparable<T> {
    override fun compareTo(other: T): Int = TODO("Not yet implemented")
}

class ConcreteSelfReferencing() : SelfReferencing<ConcreteSelfReferencing>()

fun <T : MyComparable<T>> testFun(a: T): T = a

class BaseClass<T : MyComparable<T>>(var v: T)

// KT-87523
abstract class Msg<M : Msg<M, B>, B : Msg.Builder<M, B>> {
    abstract class Builder<M : Msg<M, B>, B : Builder<M, B>>
}

fun describe(m: Msg<*, *>): String = m.toString()
fun describeBuilder(b: Msg.Builder<*, *>): String = b.toString()
