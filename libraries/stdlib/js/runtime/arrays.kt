/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package kotlin.js

import withType
import kotlin.internal.UsedFromCompilerGeneratedCode

@PublishedApi
internal external fun <T> Array(size: Int): Array<T>

@PublishedApi
internal fun <T> fillArrayVal(array: Array<T>, initValue: T): Array<T> {
    for (i in 0..array.size - 1) {
        array[i] = initValue
    }
    return array
}

internal inline fun <T> arrayWithFun(size: Int, init: (Int) -> T) = fillArrayFun(Array<T>(size), init)

internal inline fun <T> fillArrayFun(array: dynamic, init: (Int) -> T): Array<T> {
    val result = array.unsafeCast<Array<T>>()
    var i = 0
    while (i != result.size) {
        result[i] = init(i)
        ++i
    }
    return result
}

@UsedFromCompilerGeneratedCode
internal fun booleanArray(size: Int): BooleanArray = withType("BooleanArray", fillArrayVal(Array<Boolean>(size), false)).unsafeCast<BooleanArray>()

@UsedFromCompilerGeneratedCode
internal fun booleanArrayOf(arr: Array<Boolean>): BooleanArray = withType("BooleanArray", arr.asDynamic().slice()).unsafeCast<BooleanArray>()

@Suppress("UNUSED_PARAMETER")
@UsedFromCompilerGeneratedCode
internal fun charArray(size: Int): CharArray = withType("CharArray", js("new Uint16Array(size)")).unsafeCast<CharArray>()

@Suppress("UNUSED_PARAMETER")
@UsedFromCompilerGeneratedCode
internal fun charArrayOf(arr: Array<Char>): CharArray = withType("CharArray", js("new Uint16Array(arr)")).unsafeCast<CharArray>()

@UsedFromCompilerGeneratedCode
internal fun longArray(size: Int): LongArray = withType("LongArray", fillArrayVal(Array<Long>(size), 0L)).unsafeCast<LongArray>()

@UsedFromCompilerGeneratedCode
internal fun longArrayOf(arr: Array<Long>): LongArray = withType("LongArray", arr.asDynamic().slice()).unsafeCast<LongArray>()

@OptIn(JsDynamicSuperclassIntrinsic::class)
private fun <I : Any> arrayIteratorConstructor(baseCtor: JsClass<I>): JsClass<I> {
    class ArrayIterator(private val array: dynamic) : JsDynamicSuperclass(baseCtor), Iterator<Any> {
        var index = 0

        override fun hasNext(): Boolean =
            index != array.length.unsafeCast<Int>()

        override fun next(): Any = if (hasNext()) {
            array[index++]
        } else {
            throw NoSuchElementException(index.toString())
        }
    }

    return ArrayIterator::class.js.unsafeCast<JsClass<I>>()
}

private fun <I : Iterator<*>> JsClass<I>.createIterator(array: dynamic): I {
    val ctor = this
    return js("new ctor(array)").unsafeCast<I>()
}

@Suppress("MUST_BE_INITIALIZED")
private var arrayIteratorCtor: JsClass<Iterator<Any>>?

@UsedFromCompilerGeneratedCode
internal fun <T> makeArrayIterator(array: Array<T>): Iterator<T> {
    val ctor = arrayIteratorCtor.unsafeCast<JsClass<Iterator<T>>?>()
        ?: arrayIteratorConstructor(Any::class.js).unsafeCast<JsClass<Iterator<Any>>>().also {
            arrayIteratorCtor = it
        }
    return ctor.createIterator(array).unsafeCast<Iterator<T>>()
}

@Suppress("MUST_BE_INITIALIZED")
private var booleanArrayIteratorCtor: JsClass<BooleanIterator>?

@OptIn(JsIntrinsic::class)
@UsedFromCompilerGeneratedCode
internal fun makeBooleanArrayIterator(array: BooleanArray): BooleanIterator {
    val ctor = booleanArrayIteratorCtor ?: arrayIteratorConstructor(BooleanIterator::class.js).also {
        val proto = protoOf(it)
        jsAssignMethodReference(proto, BooleanIterator::nextBoolean, jsMethodReference(proto, Iterator<*>::next))
        booleanArrayIteratorCtor = it
    }
    return ctor.createIterator(array)
}

@Suppress("MUST_BE_INITIALIZED")
private var byteArrayIteratorCtor: JsClass<ByteIterator>?

@OptIn(JsIntrinsic::class)
@UsedFromCompilerGeneratedCode
internal fun makeByteArrayIterator(array: ByteArray): ByteIterator {
    val ctor = byteArrayIteratorCtor ?: arrayIteratorConstructor(ByteIterator::class.js).also {
        val proto = protoOf(it)
        jsAssignMethodReference(proto, ByteIterator::nextByte, jsMethodReference(proto, Iterator<*>::next))
        byteArrayIteratorCtor = it
    }
    return ctor.createIterator(array)
}

@Suppress("MUST_BE_INITIALIZED")
private var shortArrayIteratorCtor: JsClass<ShortIterator>?

@OptIn(JsIntrinsic::class)
@UsedFromCompilerGeneratedCode
internal fun makeShortArrayIterator(array: ShortArray): ShortIterator {
    val ctor = shortArrayIteratorCtor ?: arrayIteratorConstructor(ShortIterator::class.js).also {
        val proto = protoOf(it)
        jsAssignMethodReference(proto, ShortIterator::nextShort, jsMethodReference(proto, Iterator<*>::next))
        shortArrayIteratorCtor = it
    }
    return ctor.createIterator(array)
}

@Suppress("MUST_BE_INITIALIZED")
private var charArrayIteratorCtor: JsClass<CharIterator>?


@OptIn(JsIntrinsic::class)
@UsedFromCompilerGeneratedCode
internal fun makeCharArrayIterator(array: CharArray): CharIterator {
    val ctor = charArrayIteratorCtor ?: arrayIteratorConstructor(CharIterator::class.js).also {
        val proto = protoOf(it)
        jsAssignMethodReference(proto, CharIterator::nextChar, jsMethodReference(proto, Iterator<*>::next))

        // Char is an inline class, so we must make sure that `Iterator::next` returns a boxed value, while
        // `CharIterator::nextChar` returns unboxed value.
        // The class created in `arrayIteratorConstructor` never boxes anything.
        jsAssignMethodReference(proto, Iterator<*>::next, {
            js("this").unsafeCast<CharIterator>().nextChar().unsafeCast<Any>()
        })

        charArrayIteratorCtor = it
    }
    return ctor.createIterator(array)
}

@Suppress("MUST_BE_INITIALIZED")
private var intArrayIteratorCtor: JsClass<IntIterator>?

@OptIn(JsIntrinsic::class)
@UsedFromCompilerGeneratedCode
internal fun makeIntArrayIterator(array: IntArray): IntIterator {
    val ctor = intArrayIteratorCtor ?: arrayIteratorConstructor(IntIterator::class.js).also {
        val proto = protoOf(it)
        jsAssignMethodReference(proto, IntIterator::nextInt, jsMethodReference(proto, Iterator<*>::next))
        intArrayIteratorCtor = it
    }
    return ctor.createIterator(array)
}

@Suppress("MUST_BE_INITIALIZED")
private var floatArrayIteratorCtor: JsClass<FloatIterator>?

@OptIn(JsIntrinsic::class)
@UsedFromCompilerGeneratedCode
internal fun makeFloatArrayIterator(array: FloatArray): FloatIterator {
    val ctor = floatArrayIteratorCtor ?: arrayIteratorConstructor(FloatIterator::class.js).also {
        val proto = protoOf(it)
        jsAssignMethodReference(proto, FloatIterator::nextFloat, jsMethodReference(proto, Iterator<*>::next))
        floatArrayIteratorCtor = it
    }
    return ctor.createIterator(array)
}

@Suppress("MUST_BE_INITIALIZED")
private var doubleArrayIteratorCtor: JsClass<DoubleIterator>?

@OptIn(JsIntrinsic::class)
@UsedFromCompilerGeneratedCode
internal fun makeDoubleArrayIterator(array: DoubleArray): DoubleIterator {
    val ctor = doubleArrayIteratorCtor ?: arrayIteratorConstructor(DoubleIterator::class.js).also {
        val proto = protoOf(it)
        jsAssignMethodReference(proto, DoubleIterator::nextDouble, jsMethodReference(proto, Iterator<*>::next))
        doubleArrayIteratorCtor = it
    }
    return ctor.createIterator(array)
}

@Suppress("MUST_BE_INITIALIZED")
private var longArrayIteratorCtor: JsClass<LongIterator>?

@OptIn(JsIntrinsic::class)
@UsedFromCompilerGeneratedCode
internal fun makeLongArrayIterator(array: LongArray): LongIterator {
    val ctor = longArrayIteratorCtor ?: arrayIteratorConstructor(LongIterator::class.js).also {
        val proto = protoOf(it)
        jsAssignMethodReference(proto, LongIterator::nextLong, jsMethodReference(proto, Iterator<*>::next))
        longArrayIteratorCtor = it
    }
    return ctor.createIterator(array)
}

// TODO(KT-93819): Drop in 2.6.0
@Deprecated("", level = DeprecationLevel.HIDDEN)
@UsedFromCompilerGeneratedCode
internal fun <T> arrayIterator(array: Array<T>) = object : Iterator<T> {
    var index = 0
    override fun hasNext() = index != array.size
    override fun next() = if (index != array.size) array[index++] else throw NoSuchElementException("$index")
}

// TODO(KT-93819): Drop in 2.6.0
@Deprecated("", level = DeprecationLevel.HIDDEN)
@UsedFromCompilerGeneratedCode
internal fun booleanArrayIterator(array: BooleanArray) = object : BooleanIterator() {
    var index = 0
    override fun hasNext() = index != array.size
    override fun nextBoolean() = if (index != array.size) array[index++] else throw NoSuchElementException("$index")
}

// TODO(KT-93819): Drop in 2.6.0
@Deprecated("", level = DeprecationLevel.HIDDEN)
@UsedFromCompilerGeneratedCode
internal fun byteArrayIterator(array: ByteArray) = object : ByteIterator() {
    var index = 0
    override fun hasNext() = index != array.size
    override fun nextByte() = if (index != array.size) array[index++] else throw NoSuchElementException("$index")
}

// TODO(KT-93819): Drop in 2.6.0
@Deprecated("", level = DeprecationLevel.HIDDEN)
@UsedFromCompilerGeneratedCode
internal fun shortArrayIterator(array: ShortArray) = object : ShortIterator() {
    var index = 0
    override fun hasNext() = index != array.size
    override fun nextShort() = if (index != array.size) array[index++] else throw NoSuchElementException("$index")
}

// TODO(KT-93819): Drop in 2.6.0
@Deprecated("", level = DeprecationLevel.HIDDEN)
@UsedFromCompilerGeneratedCode
internal fun charArrayIterator(array: CharArray) = object : CharIterator() {
    var index = 0
    override fun hasNext() = index != array.size
    override fun nextChar() = if (index != array.size) array[index++] else throw NoSuchElementException("$index")
}

// TODO(KT-93819): Drop in 2.6.0
@Deprecated("", level = DeprecationLevel.HIDDEN)
@UsedFromCompilerGeneratedCode
internal fun intArrayIterator(array: IntArray) = object : IntIterator() {
    var index = 0
    override fun hasNext() = index != array.size
    override fun nextInt() = if (index != array.size) array[index++] else throw NoSuchElementException("$index")
}

// TODO(KT-93819): Drop in 2.6.0
@Deprecated("", level = DeprecationLevel.HIDDEN)
@UsedFromCompilerGeneratedCode
internal fun floatArrayIterator(array: FloatArray) = object : FloatIterator() {
    var index = 0
    override fun hasNext() = index != array.size
    override fun nextFloat() = if (index != array.size) array[index++] else throw NoSuchElementException("$index")
}

// TODO(KT-93819): Drop in 2.6.0
@Deprecated("", level = DeprecationLevel.HIDDEN)
@UsedFromCompilerGeneratedCode
internal fun doubleArrayIterator(array: DoubleArray) = object : DoubleIterator() {
    var index = 0
    override fun hasNext() = index != array.size
    override fun nextDouble() = if (index != array.size) array[index++] else throw NoSuchElementException("$index")
}

// TODO(KT-93819): Drop in 2.6.0
@Deprecated("", level = DeprecationLevel.HIDDEN)
@UsedFromCompilerGeneratedCode
internal fun longArrayIterator(array: LongArray) = object : LongIterator() {
    var index = 0
    override fun hasNext() = index != array.size
    override fun nextLong() = if (index != array.size) array[index++] else throw NoSuchElementException("$index")
}
