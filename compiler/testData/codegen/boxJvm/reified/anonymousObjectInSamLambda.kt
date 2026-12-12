// TARGET_BACKEND: JVM
// WITH_STDLIB
// FULL_JDK
// ISSUE: KT-92537, KT-34856

import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import java.util.Optional
import java.util.concurrent.CompletableFuture
import java.util.concurrent.FutureTask
import java.util.function.Function
import kotlin.reflect.typeOf

abstract class TypeRef<T> {
    val type: Type = (javaClass.genericSuperclass as ParameterizedType).actualTypeArguments[0]
}

inline fun <reified T> typeRef(): TypeRef<T> = object : TypeRef<T>() {}

fun <R> callKotlin(block: () -> R): R = block()

fun interface KFun<T, R> {
    fun apply(t: T): R
}

fun interface KCons<E> {
    fun accept(e: E)
}

fun <A, B> kmap(a: A, f: KFun<A, B>): B = f.apply(a)
fun <A, B> kmapIn(a: A, f: KFun<in A, B>): B = f.apply(a)
fun <A, B> kmapOut(a: A, f: KFun<A, out B>): B = f.apply(a)
fun <A> kconsIn(a: A, f: KCons<in A>) = f.accept(a)
fun <R> mapJava(m: Function<String, R>): R = m.apply("")
fun <R> mapJavaIn(m: Function<in String, out R>): R = m.apply("")

// Java SAM parameters with wildcards

inline fun <reified T> viaMap(): Type = Optional.of(1).map { object : TypeRef<T>() {}.type }.get()

inline fun <reified T> viaFilter(): Type? {
    var r: Type? = null
    Optional.of(1).filter {
        r = object : TypeRef<T>() {}.type
        true
    }
    return r
}

inline fun <reified T> viaIfPresent(): Type? {
    var r: Type? = null
    Optional.of(1).ifPresent { r = object : TypeRef<T>() {}.type }
    return r
}

inline fun <reified T> viaStream(): Type = listOf(1).stream().map { object : TypeRef<T>() {}.type }.findFirst().get()

inline fun <reified T> viaCompute(): Type = HashMap<Int, Type>().computeIfAbsent(1) { object : TypeRef<T>() {}.type }

// Reified parameter named as a type parameter of the SAM interface

inline fun <reified R> viaMapR(): Type = Optional.of(1).map { object : TypeRef<R>() {}.type }.get()

inline fun <reified U> viaMergeU(): Type =
    HashMap<Int, Type>(mapOf(1 to Int::class.java)).merge(1, Int::class.java) { _, _ -> object : TypeRef<U>() {}.type }!!

// Projected SAM parameters of Kotlin declarations

inline fun <reified T> viaKFunIn(): Type = kmapIn(1) { object : TypeRef<T>() {}.type }

inline fun <reified E> viaKConsIn(): Type? {
    var r: Type? = null
    kconsIn(1) { r = object : TypeRef<E>() {}.type }
    return r
}

inline fun <reified T> viaJavaIn(): Type = mapJavaIn { object : TypeRef<T>() {}.type }

// Lambda forms

inline fun <reified T> viaAnonFun(): Type = Optional.of(1).map(fun(_: Int): Type = object : TypeRef<T>() {}.type).get()

inline fun <reified T> inKotlinLambda(): Type = callKotlin { Optional.of(1).map { object : TypeRef<T>() {}.type }.get() }

inline fun <reified T> wrapsKotlinLambda(): Type = Optional.of(1).map { callKotlin { object : TypeRef<T>() {}.type } }.get()

inline fun <reified T> wrapsRun(): Type = Optional.of(1).map { run { object : TypeRef<T>() {}.type } }.get()

// Context

inline fun <reified T> viaHelper(): Type = Optional.of(1).map { typeRef<T>().type }.get()

inline fun <reified X> doubleInline(): Type = viaMap<X>()

inline fun <reified T> captures(x: Int): Type = Optional.of(1).map { object : TypeRef<T>() { val y = x }.type }.get()

object Holder {
    inline fun <reified T> member(): Type = Optional.of(1).map { object : TypeRef<T>() {}.type }.get()
}

inline fun <reified T : CharSequence> bounded(): Type = Optional.of(1).map { object : TypeRef<T>() {}.type }.get()

// Types

inline fun <reified T> listOfT(): Type = Optional.of(1).map { object : TypeRef<List<T>>() {}.type }.get()

inline fun <reified T> viaInterface(): Type = Optional.of(1).map {
    val supertype = object : Comparable<T> {
        override fun compareTo(other: T) = 0
    }.javaClass.genericInterfaces[0] as ParameterizedType
    supertype.actualTypeArguments[0]
}.get()

// SAM constructors and SAM parameters without wildcards

inline fun <reified T> viaOrElseGet(): Type = Optional.empty<Type>().orElseGet { object : TypeRef<T>() {}.type }

inline fun <reified T> viaSupplyAsync(): Type = CompletableFuture.supplyAsync { object : TypeRef<T>() {}.type }.get()

inline fun <reified V> viaCallableV(): Type = FutureTask<Type> { object : TypeRef<V>() {}.type }.also { it.run() }.get()

inline fun <reified T> samConstructor(): Type = Function<Int, Type> { object : TypeRef<T>() {}.type }.apply(1)

inline fun <reified T> samConstructorArg(): Type = Optional.of(1).map(Function<Int, Type> { object : TypeRef<T>() {}.type }).get()

inline fun <reified T> viaJavaNoIn(): Type = mapJava { object : TypeRef<T>() {}.type }

inline fun <reified T> viaKFun(): Type = kmap(1) { object : TypeRef<T>() {}.type }

inline fun <reified T> viaKFunOut(): Type = kmapOut(1) { object : TypeRef<T>() {}.type }

// Reified parameter named unlike the SAM interface's type parameters

inline fun <reified V> viaMapV(): Type = Optional.of(1).map { object : TypeRef<V>() {}.type }.get()

inline fun <reified U> viaMapU(): Type = Optional.of(1).map { object : TypeRef<U>() {}.type }.get()

inline fun <reified K> viaComputeK(): Type = HashMap<Int, Type>().computeIfAbsent(1) { object : TypeRef<K>() {}.type }

inline fun <reified V> viaKFunInV(): Type = kmapIn(1) { object : TypeRef<V>() {}.type }

inline fun <reified T> viaRunnable(): Type? {
    var r: Type? = null
    Thread { r = object : TypeRef<T>() {}.type }.run()
    return r
}

inline fun <reified T> viaCallableT(): Type = FutureTask<Type> { object : TypeRef<T>() {}.type }.also { it.run() }.get()

inline fun <reified T> viaKotlinLambda(): Type = callKotlin { object : TypeRef<T>() {}.type }

inline fun <reified T> viaFunctionValue(): Type {
    val fn: (Int) -> Type = { object : TypeRef<T>() {}.type }
    return Optional.of(1).map(fn).get()
}

// Reified operations in a SAM lambda

inline fun <reified T> classLiteral(): Any = Optional.of(1).map { T::class.java }.get()

inline fun <reified T> isCheck(): Any = Optional.of<Any>(1).map { it is T }.get()

inline fun <reified T> asCast(): Any = Optional.of<Any>("x").map { it as T }.get().javaClass

inline fun <reified T> arrayOfT(): Any = Optional.of(1).map { arrayOfNulls<T>(0).javaClass.componentType }.get()

inline fun <reified T> typeOfT(): Any = Optional.of(1).map { typeOf<T>() }.get()

// No SAM lambda

inline fun <reified T> noLambda(): Type = object : TypeRef<T>() {}.type

fun notInline(): Type = Optional.of(1).map { object : TypeRef<String>() {}.type }.get()

val failures = mutableListOf<String>()

fun check(name: String, actual: Any?, expected: Any? = String::class.java) {
    if (actual != expected) failures += "$name: $actual"
}

fun box(): String {
    val listOfString = typeRef<List<String>>().type

    check("viaMap", viaMap<String>())
    check("viaFilter", viaFilter<String>())
    check("viaIfPresent", viaIfPresent<String>())
    check("viaStream", viaStream<String>())
    check("viaCompute", viaCompute<String>())
    check("viaMapR", viaMapR<String>())
    check("viaMergeU", viaMergeU<String>())
    check("viaKFunIn", viaKFunIn<String>())
    check("viaKConsIn", viaKConsIn<String>())
    check("viaJavaIn", viaJavaIn<String>())
    check("viaAnonFun", viaAnonFun<String>())
    check("inKotlinLambda", inKotlinLambda<String>())
    check("wrapsKotlinLambda", wrapsKotlinLambda<String>())
    check("wrapsRun", wrapsRun<String>())
    check("viaHelper", viaHelper<String>())
    check("doubleInline", doubleInline<String>())
    check("captures", captures<String>(1))
    check("member", Holder.member<String>())
    check("bounded", bounded<String>())
    check("listOfT", listOfT<String>(), listOfString)
    check("viaMapOfList", viaMap<List<String>>(), listOfString)
    check("viaInterface", viaInterface<String>())
    check("viaOrElseGet", viaOrElseGet<String>())
    check("viaSupplyAsync", viaSupplyAsync<String>())
    check("viaCallableV", viaCallableV<String>())
    check("samConstructor", samConstructor<String>())
    check("samConstructorArg", samConstructorArg<String>())
    check("viaJavaNoIn", viaJavaNoIn<String>())
    check("viaKFun", viaKFun<String>())
    check("viaKFunOut", viaKFunOut<String>())
    check("viaMapV", viaMapV<String>())
    check("viaMapU", viaMapU<String>())
    check("viaComputeK", viaComputeK<String>())
    check("viaKFunInV", viaKFunInV<String>())
    check("viaRunnable", viaRunnable<String>())
    check("viaCallableT", viaCallableT<String>())
    check("viaKotlinLambda", viaKotlinLambda<String>())
    check("viaFunctionValue", viaFunctionValue<String>())
    check("classLiteral", classLiteral<String>())
    check("isCheck", isCheck<String>(), false)
    check("asCast", asCast<String>())
    check("arrayOfT", arrayOfT<String>())
    check("typeOfT", typeOfT<String>(), typeOf<String>())
    check("noLambda", noLambda<String>())
    check("notInline", notInline())

    return if (failures.isEmpty()) "OK" else "Fail: $failures"
}
