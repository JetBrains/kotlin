// LANGUAGE: +RichErrors
// WITH_STDLIB
// LAMBDAS: INDY
// SAM_CONVERSIONS: INDY

// MODULE: lib
// FILE: lib.kt

error class ParseErr

fun interface Parser {
    fun parse(s: String): Int | ParseErr
}

fun interface Handler {
    fun handle(x: String | ParseErr): String
}

fun parseWith(p: Parser, s: String): Int | ParseErr = p.parse(s)

fun handleWith(h: Handler, x: String | ParseErr): String = h.handle(x)

// MODULE: main(lib)
// FILE: main.kt

import kotlin.test.assertIs

fun parseImpl(s: String): Int | ParseErr = if (s == "1") 1 else ParseErr()

// A class of a lambda or a callable reference converted to a fun interface from another module
// must declare a method with the same JVM name as the interface's SAM method, mangled when the
// signature of the latter contains error unions (KT-91663); otherwise calls through the interface
// throw AbstractMethodError.
fun checkImplementsSam(samClass: Class<*>, impl: Any): String? {
    val samNames = samClass.declaredMethods.map { it.name }.toSet()
    val implNames = impl.javaClass.declaredMethods.map { it.name }
    if (samNames.none { it in implNames }) {
        return "FAIL: ${impl.javaClass.name} implements $implNames, the SAM method is $samNames"
    }
    return null
}

fun box(): String {
    val viaLambda = Parser { s -> if (s == "1") 1 else ParseErr() }
    checkImplementsSam(Parser::class.java, viaLambda)?.let { return it }
    assertIs<Int>(parseWith(viaLambda, "1"))
    assertIs<ParseErr>(parseWith(viaLambda, "x"))

    val captured = 1
    val viaCapture = Parser { s -> if (s == "1") captured else ParseErr() }
    checkImplementsSam(Parser::class.java, viaCapture)?.let { return it }
    assertIs<Int>(parseWith(viaCapture, "1"))

    val viaReference = Parser(::parseImpl)
    checkImplementsSam(Parser::class.java, viaReference)?.let { return it }
    assertIs<Int>(parseWith(viaReference, "1"))

    // Unlike `parseWith`, whose call site is in `lib`, this call resolves the mangled SAM name
    // from the deserialized `Parser`.
    assertIs<Int>(viaLambda.parse("1"))

    val handler = Handler { x -> if (x is String) x else "FAIL" }
    checkImplementsSam(Handler::class.java, handler)?.let { return it }
    return handleWith(handler, "OK")
}
