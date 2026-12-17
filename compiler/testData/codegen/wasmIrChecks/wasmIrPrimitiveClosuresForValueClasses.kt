// TARGET_BACKEND: WASM
// WITH_STDLIB
// ISSUE: KT-92201

// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled="kotlin.internal.SharedVariableBox.<init>" inFunction=closuredValueClassTest
// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled="kotlin.internal.SharedVariableBoxInt.<init>" inFunction=closuredValueClassTest count=1

value class SomeValue(val value: Int)

fun closuredValueClassTest(): Int {
    var closured = SomeValue(4)
    id {
        closured = SomeValue(42)
    }
    return closured.value
}

fun id(x: () -> Unit) {
    x()
}


inline value class LongValue(val x: Long)

// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled="kotlin.internal.SharedVariableBoxLong.<init>" inFunction=captureLong count=1
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled="kotlin.internal.SharedVariableBox.<init>" inFunction=captureLong
fun captureLong(): String {
    var v = LongValue(0x1_0000_0001L)
    if (v.x != 0x1_0000_0001L) return "Long before: " + v.x
    id { v = LongValue(0x2_0000_0001L) }
    if (v.x != 0x2_0000_0001L) return "Long after: " + v.x
    return "OK"
}

inline value class ByteValue(val x: Byte)

// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled="kotlin.internal.SharedVariableBoxByte.<init>" inFunction=captureByte count=1
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled="kotlin.internal.SharedVariableBox.<init>" inFunction=captureByte
fun captureByte(): String {
    var v = ByteValue(Byte.MIN_VALUE)
    if (v.x != Byte.MIN_VALUE) return "Byte before: " + v.x
    id { v = ByteValue((-1).toByte()) }
    if (v.x != (-1).toByte()) return "Byte after: " + v.x
    return "OK"
}

inline value class ShortValue(val x: Short)

// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled="kotlin.internal.SharedVariableBoxShort.<init>" inFunction=captureShort count=1
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled="kotlin.internal.SharedVariableBox.<init>" inFunction=captureShort
fun captureShort(): String {
    var v = ShortValue(Short.MIN_VALUE)
    if (v.x != Short.MIN_VALUE) return "Short before: " + v.x
    id { v = ShortValue((-32767).toShort()) }
    if (v.x.toInt() != -32767) return "Short after: " + v.x
    return "OK"
}

inline value class CharValue(val x: Char)

// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled="kotlin.internal.SharedVariableBoxChar.<init>" inFunction=captureChar count=1
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled="kotlin.internal.SharedVariableBox.<init>" inFunction=captureChar
fun captureChar(): String {
    var v = CharValue(Char.MAX_VALUE)
    if (v.x.code != 65535) return "Char before: " + v.x.code
    id { v = CharValue('\u8001') }
    if (v.x.code != 32769) return "Char after: " + v.x.code
    return "OK"
}

inline value class BooleanValue(val x: Boolean)

// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled="kotlin.internal.SharedVariableBoxBoolean.<init>" inFunction=captureBoolean count=1
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled="kotlin.internal.SharedVariableBox.<init>" inFunction=captureBoolean
fun captureBoolean(): String {
    var v = BooleanValue(true)
    if (v.x != true) return "Boolean before: " + v.x
    id { v = BooleanValue(false) }
    if (v.x != false) return "Boolean after: " + v.x
    return "OK"
}

inline value class FloatValue(val x: Float)

// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled="kotlin.internal.SharedVariableBoxFloat.<init>" inFunction=captureFloat count=1
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled="kotlin.internal.SharedVariableBox.<init>" inFunction=captureFloat
fun captureFloat(): String {
    var v = FloatValue(-0.0f)
    if (v.x.toRawBits() != Int.MIN_VALUE) return "Float negative zero: " + v.x.toRawBits()
    id { v = FloatValue(Float.NaN) }
    if (!v.x.isNaN()) return "Float NaN: " + v.x
    id { v = FloatValue(1.5f) }
    if (v.x != 1.5f) return "Float finite: " + v.x
    id { v = FloatValue(-0.0f) }
    if (v.x.toRawBits() != Int.MIN_VALUE) return "Float stored negative zero: " + v.x.toRawBits()
    return "OK"
}

inline value class DoubleValue(val x: Double)

// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled="kotlin.internal.SharedVariableBoxDouble.<init>" inFunction=captureDouble count=1
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled="kotlin.internal.SharedVariableBox.<init>" inFunction=captureDouble
fun captureDouble(): String {
    var v = DoubleValue(-0.0)
    if (v.x.toRawBits() != Long.MIN_VALUE) return "Double negative zero: " + v.x.toRawBits()
    id { v = DoubleValue(Double.NaN) }
    if (!v.x.isNaN()) return "Double NaN: " + v.x
    id { v = DoubleValue(1.0000000000000002) }
    if (v.x.toRawBits() != 0x3ff0000000000001L) return "Double finite bits: " + v.x.toRawBits()
    id { v = DoubleValue(-0.0) }
    if (v.x.toRawBits() != Long.MIN_VALUE) return "Double stored negative zero: " + v.x.toRawBits()
    return "OK"
}

inline value class InnerValue(val x: Int)
inline value class OuterValue(val inner: InnerValue)

// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled="kotlin.internal.SharedVariableBoxInt.<init>" inFunction=captureNested count=1
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled="kotlin.internal.SharedVariableBox.<init>" inFunction=captureNested
fun captureNested(): String {
    var v = OuterValue(InnerValue(7))
    if (v.inner.x != 7) return "nested before: " + v.inner.x
    id { v = OuterValue(InnerValue(19)) }
    if (v.inner.x != 19) return "nested after: " + v.inner.x
    return "OK"
}

inline value class BoundValue<T : Int>(val x: T)

// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled="kotlin.internal.SharedVariableBoxInt.<init>" inFunction=captureBound count=1
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled="kotlin.internal.SharedVariableBox.<init>" inFunction=captureBound
fun captureBound(): String {
    var v = BoundValue(7)
    if (v.x != 7) return "bound before: " + v.x
    id { v = BoundValue(19) }
    if (v.x != 19) return "bound after: " + v.x
    return "OK"
}

var failedStores = 0

fun failStore(): Nothing {
    failedStores++
    error("expected store failure")
}

// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled="kotlin.internal.SharedVariableBoxInt.<init>" inFunction=captureThrowingStore count=1
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled="kotlin.internal.SharedVariableBox.<init>" inFunction=captureThrowingStore
fun captureThrowingStore(): String {
    failedStores = 0
    var v = SomeValue(7)
    try {
        id { v = failStore() }
        return "throwing store completed"
    } catch (failure: IllegalStateException) {
        if (failure.message != "expected store failure") return "unexpected failure: $failure"
    }
    if (failedStores != 1) return "failed store calls: $failedStores"
    if (v.value != 7) return "throwing store changed value: " + v.value
    return "OK"
}

fun box(): String {
    if (closuredValueClassTest() != 42) return "FAIL: closuredValueClassTest"
    captureLong().let { if (it != "OK") return it }
    captureByte().let { if (it != "OK") return it }
    captureShort().let { if (it != "OK") return it }
    captureChar().let { if (it != "OK") return it }
    captureBoolean().let { if (it != "OK") return it }
    captureFloat().let { if (it != "OK") return it }
    captureDouble().let { if (it != "OK") return it }
    captureNested().let { if (it != "OK") return it }
    captureBound().let { if (it != "OK") return it }
    captureThrowingStore().let { if (it != "OK") return it }
    return "OK"
}
