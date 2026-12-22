// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-93002
// FILE: base.kt
external open class OtherFile {
    open fun f(x: Int): Unit
    open fun f(x: String): Unit
}

// FILE: main.kt
class <!JS_NAME_CLASH!>OtherFileImpl<!> : OtherFile() {
    <!JS_NAME_CLASH!>override fun f(x: Int)<!> {}
}

<!JS_NAME_CLASH!>object ObjectImpl<!> : OtherFile() {
    <!JS_NAME_CLASH!>override fun f(x: Int)<!> {}
}

val anonymous = <!JS_NAME_CLASH!>object<!> : OtherFile() {
    <!JS_NAME_CLASH!>override fun f(x: Int)<!> {}
}

open class Intermediate : OtherFile()

class <!JS_NAME_CLASH!>IndirectImpl<!> : Intermediate() {
    <!JS_NAME_CLASH!>override fun f(x: Int)<!> {}
}

class AllOverridden : OtherFile() {
    <!JS_NAME_CLASH!>override fun f(x: Int)<!> {}
    <!JS_NAME_CLASH!>override fun f(x: String)<!> {}
}

open class Generic<T> {
    @JsName("g") open fun f(x: T) {}
}

class <!JS_NAME_CLASH!>GenericImpl<!> : Generic<Int>() {
    <!JS_NAME_CLASH!>@JsName("g") fun h()<!> {}
}

interface Delegate {
    @JsName("g") fun f()
}

class <!JS_NAME_CLASH!>Delegating(d: Delegate)<!> : Delegate by d {
    <!JS_NAME_CLASH!>@JsName("g") fun h()<!> {}
}

interface Delegate2 {
    @JsName("g") fun f2()
}

class <!JS_NAME_CLASH, JS_NAME_CLASH!>DelegatingTwice(d: Delegate, d2: Delegate2)<!> : Delegate by d, Delegate2 by d2

interface Left {
    @JsName("g") fun f() {}
}

interface Right : Left

class <!JS_NAME_CLASH!>Intersection<!> : Left, Right {
    <!JS_NAME_CLASH!>@JsName("g") fun h()<!> {}
}

open class Accessors {
    open var p: Int
        @JsName("getP") get() = 0
        @JsName("setP") set(value) {}
}

class <!JS_NAME_CLASH!>AccessorsImpl<!> : Accessors() {
    <!JS_NAME_CLASH!>@JsName("setP") fun h()<!> {}
}

open class Property {
    @JsName("q") open val a: Int get() = 1
}

class <!JS_NAME_CLASH!>PropertyImpl<!> : Property() {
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
    @JsName("a") open fun a1() {}
    @JsName("b") open fun b1() {}
}

class <!JS_NAME_CLASH, JS_NAME_CLASH!>TwoMembersImpl<!> : TwoMembers() {
    <!JS_NAME_CLASH!>@JsName("a") fun a2()<!> {}
    <!JS_NAME_CLASH!>@JsName("b") fun b2()<!> {}
}

open class SuppressedInBase {
    @Suppress("JS_NAME_CLASH")
    @JsName("g") open fun f() {}
}

class <!JS_NAME_CLASH!>SuppressedInDerived<!> : SuppressedInBase() {
    @Suppress("JS_NAME_CLASH")
    @JsName("g") fun h() {}
}
