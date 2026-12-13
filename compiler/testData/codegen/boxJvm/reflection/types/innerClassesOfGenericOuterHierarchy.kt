// TARGET_BACKEND: JVM
// WITH_REFLECT

import kotlin.reflect.KCallable
import kotlin.reflect.KClassifier
import kotlin.test.assertEquals

class O1<T> {
    open inner class A {
        fun foo(t: T): T = t
    }

    open inner class B : A()
    inner class C : B()
}

open class O2<T> {
    open inner class A {
        fun foo(t: T): T = t
    }

    inner class M : O2<String>() {
        open inner class B : A()
        inner class C : B()
    }
}

private fun check(classifier: KClassifier, function: KCallable<*>) {
    assertEquals(classifier, function.returnType.classifier)
    assertEquals(classifier, function.parameters.last().type.classifier)
}

fun box(): String {
    check(O1::class.typeParameters.single(), O1.C::class.members.single { it.name == "foo" })
    check(String::class, O2.M.B::class.members.single { it.name == "foo" })
    check(String::class, O2.M.C::class.members.single { it.name == "foo" })

    return "OK"
}
