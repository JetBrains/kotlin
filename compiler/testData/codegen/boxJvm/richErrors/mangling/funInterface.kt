// LANGUAGE: +RichErrors
// WITH_STDLIB
// LAMBDAS: INDY
// SAM_CONVERSIONS: INDY

import kotlin.test.assertEquals
import kotlin.test.assertIs

error class ParseErr
error class OtherErr

fun interface Parser {
    fun parse(s: String): Int | ParseErr
}

fun interface Handler {
    fun handle(x: String | ParseErr): String
}

fun interface Generic<T> {
    fun accept(x: T): String
}

fun interface Specific {
    fun accept(x: String | ParseErr): String
}

// The SAM method overrides two methods, only one of which has an error union in its JVM signature.
fun interface Both : Generic<String | ParseErr>, Specific

fun interface Ordered {
    fun make(s: String): String | ParseErr | OtherErr
}

// The same union type with the error types listed in a different order.
fun interface Reordered : Ordered {
    override fun make(s: String): String | OtherErr | ParseErr
}

fun parseWith(p: Parser, s: String): Int | ParseErr = p.parse(s)

fun handleWith(h: Handler, x: String | ParseErr): String = h.handle(x)

fun parseImpl(s: String): Int | ParseErr = if (s == "1") 1 else ParseErr()

fun box(): String {
    val viaObject = object : Parser {
        override fun parse(s: String): Int | ParseErr = if (s == "1") 1 else ParseErr()
    }
    assertIs<Int>(parseWith(viaObject, "1"))

    val viaLambda = Parser { s -> if (s == "1") 1 else ParseErr() }
    assertIs<Int>(parseWith(viaLambda, "1"))
    assertIs<ParseErr>(parseWith(viaLambda, "x"))

    val viaReference = Parser(::parseImpl)
    assertIs<Int>(parseWith(viaReference, "1"))

    val handler = Handler { x -> if (x is String) x else "FAIL" }
    assertEquals("handler", handleWith(handler, "handler"))

    val both = Both { x -> if (x is String) x else "FAIL" }
    val generic: Generic<String | ParseErr> = both
    assertEquals("generic", generic.accept("generic"))
    val specific: Specific = both
    assertEquals("specific", specific.accept("specific"))

    val reordered = Reordered { s -> s }
    assertEquals("reordered", assertIs<String>(reordered.make("reordered")))
    val ordered: Ordered = reordered
    assertEquals("ordered", assertIs<String>(ordered.make("ordered")))

    return "OK"
}
