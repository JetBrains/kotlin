fun <T> call(f: () -> T): T = f()

fun <T> nextThroughBase(iterator: Iterator<T>) = iterator.next()

fun <T> assertEquals(a: T, b: T) { if (a != b) throw AssertionError("$a != $b") }

open class CustomByteIterator(val array: ByteArray): ByteIterator() {
    var index = 0

    override fun hasNext(): Boolean = index != array.size

    override fun nextByte(): Byte =
        if (index != array.size) array[index++] else throw NoSuchElementException(index.toString())
}

class PlusOneByteIterator(array: ByteArray): CustomByteIterator(array) {
    override fun nextByte(): Byte = (super.nextByte() + 1).toByte()
}

open class CustomShortIterator(val array: ShortArray): ShortIterator() {
    var index = 0

    override fun hasNext(): Boolean = index != array.size

    override fun nextShort(): Short =
        if (index != array.size) array[index++] else throw NoSuchElementException(index.toString())
}

class PlusOneShortIterator(array: ShortArray): CustomShortIterator(array) {
    override fun nextShort(): Short = (super.nextShort() + 1).toShort()
}

open class CustomIntIterator(val array: IntArray): IntIterator() {
    var index = 0

    override fun hasNext(): Boolean = index != array.size

    override fun nextInt(): Int =
        if (index != array.size) array[index++] else throw NoSuchElementException(index.toString())
}

class PlusOneIntIterator(array: IntArray): CustomIntIterator(array) {
    override fun nextInt(): Int = super.nextInt() + 1
}

open class CustomFloatIterator(val array: FloatArray): FloatIterator() {
    var index = 0

    override fun hasNext(): Boolean = index != array.size

    override fun nextFloat(): Float =
        if (index != array.size) array[index++] else throw NoSuchElementException(index.toString())
}

class PlusOneFloatIterator(array: FloatArray): CustomFloatIterator(array) {
    override fun nextFloat(): Float = super.nextFloat() + 1.0f
}

open class CustomLongIterator(val array: LongArray): LongIterator() {
    var index = 0

    override fun hasNext(): Boolean = index != array.size

    override fun nextLong(): Long =
        if (index != array.size) array[index++] else throw NoSuchElementException(index.toString())
}

class PlusOneLongIterator(array: LongArray): CustomLongIterator(array) {
    override fun nextLong(): Long = super.nextLong() + 1L
}

open class CustomDoubleIterator(val array: DoubleArray): DoubleIterator() {
    var index = 0

    override fun hasNext(): Boolean = index != array.size

    override fun nextDouble(): Double =
        if (index != array.size) array[index++] else throw NoSuchElementException(index.toString())
}

class PlusOneDoubleIterator(array: DoubleArray): CustomDoubleIterator(array) {
    override fun nextDouble(): Double = super.nextDouble() + 1.0
}

open class CustomBooleanIterator(val array: BooleanArray): BooleanIterator() {
    var index = 0

    override fun hasNext(): Boolean = index != array.size

    override fun nextBoolean(): Boolean =
        if (index != array.size) array[index++] else throw NoSuchElementException(index.toString())
}

class NegatingBooleanIterator(array: BooleanArray): CustomBooleanIterator(array) {
    override fun nextBoolean(): Boolean = !super.nextBoolean()
}

open class CustomCharIterator(val array: CharArray): CharIterator() {
    var index = 0

    override fun hasNext(): Boolean = index != array.size

    override fun nextChar(): Char =
        if (index != array.size) array[index++] else throw NoSuchElementException(index.toString())
}

@Suppress("WRONG_MULTIPLE_INHERITANCE") // TODO: Remove this suppression when KT-93153 is fixed
class PlusOneCharIterator(array: CharArray): CustomCharIterator(array) {
    override fun nextChar(): Char = super.nextChar() + 1
}

fun box(): String {
    val byteIterator = CustomByteIterator(byteArrayOf(1.toByte(), 2.toByte(), 3.toByte(), 4.toByte(), 5.toByte()))
    assertEquals(true, byteIterator.hasNext())
    assertEquals(1.toByte(), byteIterator.nextByte())
    assertEquals(true, byteIterator.hasNext())
    assertEquals(2.toByte(), byteIterator.next())
    assertEquals(true, byteIterator.hasNext())
    assertEquals(3.toByte(), call(byteIterator::nextByte))
    assertEquals(true, call(byteIterator::hasNext))
    assertEquals(4.toByte(), call(byteIterator::next))
    assertEquals(true, byteIterator.hasNext())
    assertEquals(5.toByte(), nextThroughBase(byteIterator))
    assertEquals(false, byteIterator.hasNext())

    val plusOneByteIterator = PlusOneByteIterator(byteArrayOf(1.toByte(), 2.toByte(), 3.toByte(), 4.toByte(), 5.toByte()))
    assertEquals(true, plusOneByteIterator.hasNext())
    assertEquals(2.toByte(), plusOneByteIterator.nextByte())
    assertEquals(true, plusOneByteIterator.hasNext())
    assertEquals(3.toByte(), plusOneByteIterator.next())
    assertEquals(true, plusOneByteIterator.hasNext())
    assertEquals(4.toByte(), call(plusOneByteIterator::nextByte))
    assertEquals(true, call(plusOneByteIterator::hasNext))
    assertEquals(5.toByte(), call(plusOneByteIterator::next))
    assertEquals(true, plusOneByteIterator.hasNext())
    assertEquals(6.toByte(), nextThroughBase(plusOneByteIterator))
    assertEquals(false, plusOneByteIterator.hasNext())

    val shortIterator = CustomShortIterator(shortArrayOf(1.toShort(), 2.toShort(), 3.toShort(), 4.toShort(), 5.toShort()))
    assertEquals(true, shortIterator.hasNext())
    assertEquals(1.toShort(), shortIterator.nextShort())
    assertEquals(true, shortIterator.hasNext())
    assertEquals(2.toShort(), shortIterator.next())
    assertEquals(true, shortIterator.hasNext())
    assertEquals(3.toShort(), call(shortIterator::nextShort))
    assertEquals(true, call(shortIterator::hasNext))
    assertEquals(4.toShort(), call(shortIterator::next))
    assertEquals(true, shortIterator.hasNext())
    assertEquals(5.toShort(), nextThroughBase(shortIterator))
    assertEquals(false, shortIterator.hasNext())

    val plusOneShortIterator = PlusOneShortIterator(shortArrayOf(1.toShort(), 2.toShort(), 3.toShort(), 4.toShort(), 5.toShort()))
    assertEquals(true, plusOneShortIterator.hasNext())
    assertEquals(2.toShort(), plusOneShortIterator.nextShort())
    assertEquals(true, plusOneShortIterator.hasNext())
    assertEquals(3.toShort(), plusOneShortIterator.next())
    assertEquals(true, plusOneShortIterator.hasNext())
    assertEquals(4.toShort(), call(plusOneShortIterator::nextShort))
    assertEquals(true, call(plusOneShortIterator::hasNext))
    assertEquals(5.toShort(), call(plusOneShortIterator::next))
    assertEquals(true, plusOneShortIterator.hasNext())
    assertEquals(6.toShort(), nextThroughBase(plusOneShortIterator))
    assertEquals(false, plusOneShortIterator.hasNext())

    val intIterator = CustomIntIterator(intArrayOf(1, 2, 3, 4, 5))
    assertEquals(true, intIterator.hasNext())
    assertEquals(1, intIterator.nextInt())
    assertEquals(true, intIterator.hasNext())
    assertEquals(2, intIterator.next())
    assertEquals(true, intIterator.hasNext())
    assertEquals(3, call(intIterator::nextInt))
    assertEquals(true, call(intIterator::hasNext))
    assertEquals(4, call(intIterator::next))
    assertEquals(true, intIterator.hasNext())
    assertEquals(5, nextThroughBase(intIterator))
    assertEquals(false, intIterator.hasNext())

    val plusOneIntIterator = PlusOneIntIterator(intArrayOf(1, 2, 3, 4, 5))
    assertEquals(true, plusOneIntIterator.hasNext())
    assertEquals(2, plusOneIntIterator.nextInt())
    assertEquals(true, plusOneIntIterator.hasNext())
    assertEquals(3, plusOneIntIterator.next())
    assertEquals(true, plusOneIntIterator.hasNext())
    assertEquals(4, call(plusOneIntIterator::nextInt))
    assertEquals(true, call(plusOneIntIterator::hasNext))
    assertEquals(5, call(plusOneIntIterator::next))
    assertEquals(true, plusOneIntIterator.hasNext())
    assertEquals(6, nextThroughBase(plusOneIntIterator))
    assertEquals(false, plusOneIntIterator.hasNext())

    val floatIterator = CustomFloatIterator(floatArrayOf(1.0f, 2.0f, 3.0f, 4.0f, 5.0f))
    assertEquals(true, floatIterator.hasNext())
    assertEquals(1.0f, floatIterator.nextFloat())
    assertEquals(true, floatIterator.hasNext())
    assertEquals(2.0f, floatIterator.next())
    assertEquals(true, floatIterator.hasNext())
    assertEquals(3.0f, call(floatIterator::nextFloat))
    assertEquals(true, call(floatIterator::hasNext))
    assertEquals(4.0f, call(floatIterator::next))
    assertEquals(true, floatIterator.hasNext())
    assertEquals(5.0f, nextThroughBase(floatIterator))
    assertEquals(false, floatIterator.hasNext())

    val plusOneFloatIterator = PlusOneFloatIterator(floatArrayOf(1.0f, 2.0f, 3.0f, 4.0f, 5.0f))
    assertEquals(true, plusOneFloatIterator.hasNext())
    assertEquals(2.0f, plusOneFloatIterator.nextFloat())
    assertEquals(true, plusOneFloatIterator.hasNext())
    assertEquals(3.0f, plusOneFloatIterator.next())
    assertEquals(true, plusOneFloatIterator.hasNext())
    assertEquals(4.0f, call(plusOneFloatIterator::nextFloat))
    assertEquals(true, call(plusOneFloatIterator::hasNext))
    assertEquals(5.0f, call(plusOneFloatIterator::next))
    assertEquals(true, plusOneFloatIterator.hasNext())
    assertEquals(6.0f, nextThroughBase(plusOneFloatIterator))
    assertEquals(false, plusOneFloatIterator.hasNext())
    
    val longIterator = CustomLongIterator(longArrayOf(1L, 2L, 3L, 4L, 5L))
    assertEquals(true, longIterator.hasNext())
    assertEquals(1L, longIterator.nextLong())
    assertEquals(true, longIterator.hasNext())
    assertEquals(2L, longIterator.next())
    assertEquals(true, longIterator.hasNext())
    assertEquals(3L, call(longIterator::nextLong))
    assertEquals(true, call(longIterator::hasNext))
    assertEquals(4L, call(longIterator::next))
    assertEquals(true, longIterator.hasNext())
    assertEquals(5L, nextThroughBase(longIterator))
    assertEquals(false, longIterator.hasNext())

    val plusOneLongIterator = PlusOneLongIterator(longArrayOf(1L, 2L, 3L, 4L, 5L))
    assertEquals(true, plusOneLongIterator.hasNext())
    assertEquals(2L, plusOneLongIterator.nextLong())
    assertEquals(true, plusOneLongIterator.hasNext())
    assertEquals(3L, plusOneLongIterator.next())
    assertEquals(true, plusOneLongIterator.hasNext())
    assertEquals(4L, call(plusOneLongIterator::nextLong))
    assertEquals(true, call(plusOneLongIterator::hasNext))
    assertEquals(5L, call(plusOneLongIterator::next))
    assertEquals(true, plusOneLongIterator.hasNext())
    assertEquals(6L, nextThroughBase(plusOneLongIterator))
    assertEquals(false, plusOneLongIterator.hasNext())

    val doubleIterator = CustomDoubleIterator(doubleArrayOf(1.0, 2.0, 3.0, 4.0, 5.0))
    assertEquals(true, doubleIterator.hasNext())
    assertEquals(1.0, doubleIterator.nextDouble())
    assertEquals(true, doubleIterator.hasNext())
    assertEquals(2.0, doubleIterator.next())
    assertEquals(true, doubleIterator.hasNext())
    assertEquals(3.0, call(doubleIterator::nextDouble))
    assertEquals(true, call(doubleIterator::hasNext))
    assertEquals(4.0, call(doubleIterator::next))
    assertEquals(true, doubleIterator.hasNext())
    assertEquals(5.0, nextThroughBase(doubleIterator))
    assertEquals(false, doubleIterator.hasNext())

    val plusOneDoubleIterator = PlusOneDoubleIterator(doubleArrayOf(1.0, 2.0, 3.0, 4.0, 5.0))
    assertEquals(true, plusOneDoubleIterator.hasNext())
    assertEquals(2.0, plusOneDoubleIterator.nextDouble())
    assertEquals(true, plusOneDoubleIterator.hasNext())
    assertEquals(3.0, plusOneDoubleIterator.next())
    assertEquals(true, plusOneDoubleIterator.hasNext())
    assertEquals(4.0, call(plusOneDoubleIterator::nextDouble))
    assertEquals(true, call(plusOneDoubleIterator::hasNext))
    assertEquals(5.0, call(plusOneDoubleIterator::next))
    assertEquals(true, plusOneDoubleIterator.hasNext())
    assertEquals(6.0, nextThroughBase(plusOneDoubleIterator))
    assertEquals(false, plusOneDoubleIterator.hasNext())

    val booleanIterator = CustomBooleanIterator(booleanArrayOf(false, true, true, false, true))
    assertEquals(true, booleanIterator.hasNext())
    assertEquals(false, booleanIterator.nextBoolean())
    assertEquals(true, booleanIterator.hasNext())
    assertEquals(true, booleanIterator.next())
    assertEquals(true, booleanIterator.hasNext())
    assertEquals(true, call(booleanIterator::nextBoolean))
    assertEquals(true, call(booleanIterator::hasNext))
    assertEquals(false, call(booleanIterator::next))
    assertEquals(true, booleanIterator.hasNext())
    assertEquals(true, nextThroughBase(booleanIterator))
    assertEquals(false, booleanIterator.hasNext())

    val negatingBooleanIterator = NegatingBooleanIterator(booleanArrayOf(false, true, true, false, true))
    assertEquals(true, negatingBooleanIterator.hasNext())
    assertEquals(true, negatingBooleanIterator.nextBoolean())
    assertEquals(true, negatingBooleanIterator.hasNext())
    assertEquals(false, negatingBooleanIterator.next())
    assertEquals(true, negatingBooleanIterator.hasNext())
    assertEquals(false, call(negatingBooleanIterator::nextBoolean))
    assertEquals(true, call(negatingBooleanIterator::hasNext))
    assertEquals(true, call(negatingBooleanIterator::next))
    assertEquals(true, negatingBooleanIterator.hasNext())
    assertEquals(false, nextThroughBase(negatingBooleanIterator))
    assertEquals(false, negatingBooleanIterator.hasNext())

    val charIterator = CustomCharIterator(charArrayOf('a', 'b', 'c', 'd', 'e'))
    assertEquals(true, charIterator.hasNext())
    assertEquals('a', charIterator.nextChar())
    assertEquals(true, charIterator.hasNext())
    assertEquals('b', charIterator.next())
    assertEquals(true, charIterator.hasNext())
    assertEquals('c', call(charIterator::nextChar))
    assertEquals(true, call(charIterator::hasNext))
    assertEquals('d', call(charIterator::next))
    assertEquals(true, charIterator.hasNext())
    assertEquals('e', nextThroughBase(charIterator))
    assertEquals(false, charIterator.hasNext())

    val plusOneCharIterator = PlusOneCharIterator(charArrayOf('a', 'b', 'c', 'd', 'e'))
    assertEquals(true, plusOneCharIterator.hasNext())
    assertEquals('b', plusOneCharIterator.nextChar())
    assertEquals(true, plusOneCharIterator.hasNext())
    assertEquals('c', plusOneCharIterator.next())
    assertEquals(true, plusOneCharIterator.hasNext())
    assertEquals('d', call(plusOneCharIterator::nextChar))
    assertEquals(true, call(plusOneCharIterator::hasNext))
    assertEquals('e', call(plusOneCharIterator::next))
    assertEquals(true, plusOneCharIterator.hasNext())
    assertEquals('f', nextThroughBase(plusOneCharIterator))
    assertEquals(false, plusOneCharIterator.hasNext())

    return "OK"
}
