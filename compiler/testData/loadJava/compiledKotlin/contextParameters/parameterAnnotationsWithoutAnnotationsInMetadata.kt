// TARGET_BACKEND: JVM
// LANGUAGE: +ContextParameters, -AnnotationsInMetadata
// ISSUE: KT-92797
package test

annotation class Ann(val s: String)

context(@Ann("c") c: String)
fun Int.contextOnly() {}

context(c: String)
fun @receiver:Ann("receiver") Int.receiverOnly() {}

context(c: String)
fun valueParametersOnly(@Ann("x") x: Int, @Ann("y") y: Int) {}

context(@Ann("a") a: String, @Ann("b") b: Long)
fun @receiver:Ann("receiver") Int.all(@Ann("x") x: Int, @Ann("y") y: Int) {}

context(@Ann("c") c: String)
val Int.contextOnlyProperty: Int get() = 0

context(c: String)
var setterParameterOnlyProperty: Int
    get() = 0
    set(@Ann("value") value) {}

context(@Ann("a") a: String, @Ann("b") b: Long)
var @receiver:Ann("receiver") Int.allProperty: Int
    get() = 0
    set(@Ann("value") value) {}

class C {
    context(@Ann("c") c: String)
    fun Int.contextOnly() {}

    context(@Ann("a") a: String, @Ann("b") b: Long)
    fun @receiver:Ann("receiver") Int.all(@Ann("x") x: Int, @Ann("y") y: Int) {}
}
