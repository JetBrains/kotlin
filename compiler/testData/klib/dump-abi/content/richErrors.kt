// LANGUAGE: +RichErrors
// MODULE: rich_errors_library

package rich_errors.test

error class Err
error class Err2

fun mapInt(x: Int): Int | Err = x

fun <T: NonError, E: RichError> produceGenericUnion(x: T, y: E, z: Boolean): T | E = if (z) x else y

fun consumeUnion(x: Int | Err): Int = if (x is Int) x else 0

fun <T: NonError, E: RichError> consumeGenericUnion(x: T | E): T = if (x is NonError) @Suppress("UNCHECKED_CAST") (x as T) else error("x is error")

fun overload(x: Int | Err) {}
fun overload(x: String | Err) {}

fun <E: RichError> errorVariantsOrder1(x: Int | Err | Err2 | E) {}
fun <E: RichError> errorVariantsOrder2(x: Int | E | Err2 | Err) {}
