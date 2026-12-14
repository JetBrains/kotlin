// LANGUAGE: +ContextReceivers, -ContextParameters

annotation class MyAnnotation

context(A, B)
@MyAnnotation
private open class ContextReceiversOnClass {

}

context(A)
class ContextReceiversOnClassWithConstructors(val x: Int) {
    constructor(s: String) : this(s.length)
}

class A {
    val valueA: Int = 10
}

class B {
    val valueB: Int = 11
}
