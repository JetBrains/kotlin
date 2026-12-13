// TARGET_BACKEND: JVM
// WITH_REFLECT
// LANGUAGE: -AnnotationsInMetadata

package test

import kotlin.reflect.*
import kotlin.reflect.jvm.*
import kotlin.test.*

object Obj {
    @JvmStatic
    var member = ""

    @JvmStatic
    private var privateMember = ""

    private var storage = "_"
    @JvmStatic var String.extension: String
        get() = storage
        set(value) { storage = this + storage + value }
}

fun box(): String {
    val member = Obj::class.members.single { it.name == "member" } as KMutableProperty1<Any?, String>
    assertEquals("public static final java.lang.String test.Obj.getMember()", member.javaGetter?.toString())
    assertEquals("public static final void test.Obj.setMember(java.lang.String)", member.javaSetter?.toString())
    member.set(Obj, "a")
    assertEquals("a", member.get(Obj))
    assertFailsWith<IllegalArgumentException> { member.get(Any()) }
    assertFailsWith<IllegalArgumentException> { member.set(Any(), "wrong receiver") }
    val boundMember = Obj::member
    boundMember.set("b")
    assertEquals("b", boundMember.get())

    val privateMember = Obj::class.members.single { it.name == "privateMember" } as KMutableProperty1<Any?, String>
    assertEquals(null, privateMember.javaGetter)
    assertEquals(null, privateMember.javaSetter)
    assertFalse(privateMember.isAccessible)
    privateMember.isAccessible = true
    assertTrue(privateMember.isAccessible)
    privateMember.set(Obj, "a")
    assertEquals("a", privateMember.get(Obj))
    assertFailsWith<IllegalArgumentException> { privateMember.get(Any()) }
    assertFailsWith<IllegalArgumentException> { privateMember.set(Any(), "wrong receiver") }

    val extension = Obj::class.members.single { it.name == "extension" } as KMutableProperty2<Any?, String, String>
    assertEquals("public static final java.lang.String test.Obj.getExtension(java.lang.String)", extension.javaGetter?.toString())
    assertEquals("public static final void test.Obj.setExtension(java.lang.String,java.lang.String)", extension.javaSetter?.toString())
    extension.set(Obj, "a", "b")
    assertEquals("a_b", extension.get(Obj, ""))
    assertFailsWith<IllegalArgumentException> { extension.get(Any(), "") }
    assertFailsWith<IllegalArgumentException> { extension.set(Any(), "", "") }

    return "OK"
}
