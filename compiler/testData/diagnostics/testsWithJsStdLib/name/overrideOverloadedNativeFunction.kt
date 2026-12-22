// RUN_PIPELINE_TILL: FRONTEND
external open class A {
    open fun f(x: Int): Unit

    open fun f(x: String): Unit
}

class <!JS_NAME_CLASH!>InheritClass<!> : A() {
    <!JS_NAME_CLASH!>override fun f(x: Int): Unit<!> { }
}
