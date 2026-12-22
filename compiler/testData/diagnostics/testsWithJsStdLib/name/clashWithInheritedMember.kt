// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-93002
// FILE: base.kt
external open class OtherFile {
    open fun f(x: Int): Unit
    open fun f(x: String): Unit
}

// FILE: main.kt
class OtherFileImpl : OtherFile() {
    <!JS_NAME_CLASH!>override fun f(x: Int)<!> {}
}

object ObjectImpl : OtherFile() {
    <!JS_NAME_CLASH, JS_NAME_CLASH, JS_NAME_CLASH, JS_NAME_CLASH!><!JS_NAME_CLASH!>override fun f(x: Int)<!> {}
}<!>

val anonymous = object : OtherFile() {
    <!JS_NAME_CLASH!>override fun f(x: Int)<!> {}
}

open class Intermediate : OtherFile()

class IndirectImpl : Intermediate() {
    <!JS_NAME_CLASH!>override fun f(x: Int)<!> {}
}

class AllOverridden : OtherFile() {
    <!JS_NAME_CLASH!>override fun f(x: Int)<!> {}
    <!JS_NAME_CLASH!>override fun f(x: String)<!> {}
}

open class Generic<T> {
    <!JS_NAME_CLASH!>@JsName("g") open fun f(x: T)<!> {}
}

class GenericImpl : Generic<Int>() {
    <!JS_NAME_CLASH!>@JsName("g") fun h()<!> {}
}

interface Delegate {
    <!JS_NAME_CLASH, JS_NAME_CLASH!>@JsName("g") fun f()<!>
}

class Delegating(d: Delegate) : Delegate by d {
    <!JS_NAME_CLASH!>@JsName("g") fun h()<!> {}
}

interface Delegate2 {
    <!JS_NAME_CLASH!>@JsName("g") fun f2()<!>
}

class DelegatingTwice(d: Delegate, d2: Delegate2) : Delegate by d, Delegate2 by d2

interface Left {
    <!JS_NAME_CLASH!>@JsName("g") fun f()<!> {}
}

interface Right : Left

class Intersection : Left, Right {
    <!JS_NAME_CLASH!>@JsName("g") fun h()<!> {}
}

open class Accessors {
    open var p: Int
        @JsName("getP") get() = 0
        <!JS_NAME_CLASH!>@JsName("setP") set(value)<!> {}
}

class AccessorsImpl : Accessors() {
    <!JS_NAME_CLASH!>@JsName("setP") fun h()<!> {}
}

open class Property {
    <!JS_NAME_CLASH!>@JsName("q") open val a: Int<!> get() = 1
}

class PropertyImpl : Property() {
    <!JS_NAME_CLASH!>@JsName("q") fun b()<!> = 2
}

interface GenericAccessor<T> {
    val p: T
        @JsName("getP") get
}

abstract class <!JS_NAME_CLASH!>GenericAccessorImpl<!> : GenericAccessor<Int> {
    <!JS_NAME_CLASH!>@JsName("getP") fun h()<!> {}
}

class <!JS_NAME_CLASH!>DelegatingAccessor(d: GenericAccessor<Int>)<!> : GenericAccessor<Int> by d {
    <!JS_NAME_CLASH!>@JsName("getP") fun h()<!> {}
}

open class TwoMembers {
    <!JS_NAME_CLASH!>@JsName("a") open fun a1()<!> {}
    <!JS_NAME_CLASH!>@JsName("b") open fun b1()<!> {}
}

class TwoMembersImpl : TwoMembers() {
    <!JS_NAME_CLASH!>@JsName("a") fun a2()<!> {}
    <!JS_NAME_CLASH!>@JsName("b") fun b2()<!> {}
}

open class SuppressedInBase {
    <!JS_NAME_CLASH!>@Suppress("JS_NAME_CLASH")
    @JsName("g") open fun f()<!> {}
}

class SuppressedInDerived : SuppressedInBase() {
    @Suppress("JS_NAME_CLASH")
    @JsName("g") fun h() {}
}
