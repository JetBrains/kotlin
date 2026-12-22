// LANGUAGE: +RichErrors
// WITH_STDLIB
// LAMBDAS: INDY
// SAM_CONVERSIONS: INDY

import kotlin.test.assertEquals

error class Err

fun produce(ok: Boolean): String | Err = if (ok) "OK" else Err()

fun interface Action {
    fun run(): String
}

fun box(): String {
    val r = produce(true)

    val takesUnion: (String | Err) -> String = { x -> if (x is String) x else "FAIL" }
    assertEquals("OK", takesUnion(r))

    val capturesUnion: () -> String = { if (r is String) r else "FAIL" }
    assertEquals("OK", capturesUnion())

    val action = Action { if (r is String) r else "FAIL" }
    assertEquals("OK", action.run())

    var result = ""
    val runnable = Runnable { result = if (r is String) r else "FAIL" }
    runnable.run()
    assertEquals("OK", result)

    return "OK"
}
