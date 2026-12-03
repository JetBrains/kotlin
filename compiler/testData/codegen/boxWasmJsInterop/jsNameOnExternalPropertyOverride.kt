// ISSUE: KT-88726
// An external class overrides properties of an external base class without @JsName: the override inherits the JS name of the base

// FILE: lib.js
globalThis.A = class A {};

globalThis.B = class B extends globalThis.A {
    constructor() {
        super();
        this.x_ = "B.x_";
        this.x = "B.x";
        this.y_ = "B.y_";
        this.y = "B.y";
    }
};

// FILE: main.kt
package foo

open external class A {
    @JsName("x_")
    open val x: String

    @JsName("y_")
    open var y: String
}

external class B : A {
    override val x: String

    override var y: String
}

fun rawY(o: B): String = js("o.y")

fun rawY_(o: B): String = js("o.y_")

fun box(): String {
    val b = B()
    val a: A = b

    if (b.x != "B.x_") return "Fail 1: ${b.x}"
    if (a.x != "B.x_") return "Fail 2: ${a.x}"
    if (b.y != "B.y_") return "Fail 3: ${b.y}"
    if (a.y != "B.y_") return "Fail 4: ${a.y}"

    b.y = "set1"
    if (rawY_(b) != "set1") return "Fail 5: ${rawY_(b)}"
    if (rawY(b) != "B.y") return "Fail 6: ${rawY(b)}"
    if (a.y != "set1") return "Fail 7: ${a.y}"

    a.y = "set2"
    if (rawY_(b) != "set2") return "Fail 8: ${rawY_(b)}"
    if (rawY(b) != "B.y") return "Fail 9: ${rawY(b)}"
    if (b.y != "set2") return "Fail 10: ${b.y}"

    return "OK"
}
