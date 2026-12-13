// WITH_STDLIB

@file:OptIn(ExperimentalStdlibApi::class)

@JvmInline
value class NullableInt(val i: Int?)

@JvmInline
value class NullableString(val s: String?)

@JvmInline
value class NotNullString(val s: String)

@JvmInline
value class Nested(val n: NullableString)

@JvmInline
value class Generic<T>(val t: T)

fun nullableInt(x: NullableInt): NullableInt = x
fun nullableString(x: NullableString): NullableString = x
fun notNullString(x: NotNullString): NotNullString = x
fun nested(x: Nested): Nested = x
fun genericNullable(x: Generic<String?>): Generic<String?> = x
fun genericNotNull(x: Generic<String>): Generic<String> = x
fun <T> genericTypeParameter(x: Generic<T>): Generic<T> = x

fun nullableIntOrNull(x: NullableInt?): NullableInt? = x
fun nullableStringOrNull(x: NullableString?): NullableString? = x
fun notNullStringOrNull(x: NotNullString?): NotNullString? = x

class Holder(var nullableString: NullableString, var notNullString: NotNullString)

@JvmExposeBoxed
fun exposed(x: NullableString): NullableString = x

interface Supplier<T> {
    fun get(): T
}

class NullableStringSupplier(val value: NullableString) : Supplier<NullableString> {
    override fun get(): NullableString = value
}
