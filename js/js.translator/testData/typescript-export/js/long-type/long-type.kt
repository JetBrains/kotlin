// IGNORE_BACKEND: JS_IR
// IGNORE_ANALYSIS_API_BASED_TYPESCRIPT_EXPORT: JS_IR
// CHECK_TYPESCRIPT_DECLARATIONS
// TSC_TARGET: es2020
// RUN_PLAIN_BOX_FUNCTION
// SKIP_NODE_JS
// INFER_MAIN_MODULE
// LANGUAGE: +ContextParameters
// MODULE: JS_TESTS
// WITH_STDLIB
// FILE: long-type.kt
package foo

@JsExport
val _long: Long = 1L

@JsExport
val _ulong: ULong = ULong.MAX_VALUE

@JsExport
val _long_array: LongArray = longArrayOf(1L)

@JsExport
val _ulong_array: ULongArray = ulongArrayOf(ULong.MAX_VALUE)

@JsExport
val _array_long: Array<Long> = arrayOf(1L)

@JsExport
val _array_ulong: Array<ULong> = arrayOf(ULong.MAX_VALUE)

@JsExport
<!MUST_BE_INITIALIZED!>var myVar: Long<!>
    get() = field
    set(value) { field = value + 1L }

// Nullable types
@JsExport
val _n_long: Long? = 1?.toLong()

// Functions with parameters
@JsExport
fun funWithLongParameters(a: Long, b: Long) = a + b

@JsExport
fun funWithLongDefaultParameters(a: Long = 1L, b: Long = a) = a + b

@JsExport
fun varargLong(vararg x: Long): Int =
    x.size

@JsExport
fun varargULong(vararg x: ULong): Int =
    x.size

@JsExport
fun <T : Long> funWithTypeParameter(a: T, b: T) = a + b

@JsExport
fun <<!INCONSISTENT_TYPE_PARAMETER_BOUNDS!>T<!>> funWithTypeParameterWithTwoUpperBounds(a: T, b: T) where T : Comparable<T>, T : Long = a + b

// No INCONSISTENT_TYPE_PARAMETER_BOUNDS, weird huh?
@JsExport
fun <T, R: Long> funWithTypeParameterWithTypeParameterUpperBound(a: T, b: R) where T: R, T : Comparable<R> = a + b

@JsExport
context(long: Long)
fun funWithContextParameter() = long

// Inline functions
@JsExport
inline fun inlineFun(a: Long, b: Long) = a + b

@JsExport
inline fun <T : Long> inlineFunWithTypeParameter(a: T, b: T) = a + b

@JsExport
inline fun inlineFunDefaultParameters(a: Long = 1L, b: Long = a) = a + b

// Function with extension receiver
@JsExport
fun Long.extensionFun() = this

// Local entities
@JsExport
fun globalFun(a: Long): Long {
    fun localFun(): Long = a

    return localFun()
}

@JsExport
object objectWithLong {
    val long = 1L
}

// Constructors
@JsExport
open class A(open val a: Long)

@JsExport
class B private constructor(val b: Long) {
    @JsName("snd_constructor")
    constructor() : this(1L) {}
}

@JsExport
class C(override val a: Long) : A(1L)

@JsExport
class D {
    class N(val n: Long)
    inner class I(val i: Long)
}

// Fun interface
@JsExport
fun interface funInterface {
    fun getLong(a: Long): Long
}

@JsExport
val funInterfaceInheritor1 = object : funInterface {
    override fun getLong(a: Long): Long = a
}

@JsExport
val funInterfaceInheritor2: funInterface = { it }
