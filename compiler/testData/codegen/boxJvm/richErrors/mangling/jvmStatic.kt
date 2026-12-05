// LANGUAGE: +RichErrors
// WITH_STDLIB
// FULL_JDK

import java.lang.reflect.Modifier

import kotlin.test.assertEquals

error class Err

class Host {
    companion object {
        @JvmStatic
        fun foo(x: String | Err): String = if (x is String) x else "FAIL"

        @JvmStatic
        val prop: String | Err get() = "prop"

        // Mangling of @JvmStatic external functions is not quite correct right now
        // TODO: link KT ticket
        // TODO: uncomment when fixed
        // @JvmStatic
        // external fun ext(x: String | Err): String
    }
}

fun methodName(klass: Class<*>, prefix: String, isStatic: Boolean): String? =
    klass.declaredMethods.singleOrNull { it.name.startsWith(prefix) && Modifier.isStatic(it.modifiers) == isStatic }?.name

fun box(): String {
    for (prefix in listOf("foo", "getProp")) {
        val target = methodName(Host.Companion::class.java, prefix, isStatic = false)
            ?: return "FAIL: no $prefix method in the companion"
        val proxy = methodName(Host::class.java, prefix, isStatic = true)
            ?: return "FAIL: no static $prefix proxy in the outer class"
        assertEquals(target, proxy)
    }

    val fooProxy = Host::class.java.declaredMethods.single { it.name.startsWith("foo") }
    assertEquals("proxy", fooProxy.invoke(null, "proxy"))

    // UnsatisfiedLinkError is a sign of correct mangling. Currently fails with NoSuchMethodError.
    // try {
    //     Host.ext("ext")
    //     return "FAIL: UnsatisfiedLinkError expected"
    // } catch (e: UnsatisfiedLinkError) {
    // }

    return Host.foo("OK")
}
