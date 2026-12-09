// IGNORE_KLIB_RUNTIME_ERRORS_WITH_CUSTOM_SECOND_STAGE: Wasm-JS:2.5
// ^^^ Not a forward compatibility breach, but an effect of the regression test added for KT-52223:
//     K/Wasm backend 2.5.0 runs the file initializers whenever a lambda or a function reference declared in that file is invoked,
//     before its body.
//     The test fails the same way when both stages are 2.5.0.
//     This test passes with K/Wasm backend 2.4.0 and with K/JS backends, unlike `eagerInitializationLambdaInvocation.kt`. Fixed in 2.5.20.
// FILE: log.kt

var l = ""
fun log(a: String) {
    l += a + ";"
}

// FILE: main.kt

fun box(): String {
    log("S")
    val t = Foo()
    log("M")
    t.reference()
    log("E")

    if (l != "S;Foo init;M;target prop;target;E;") return l
    return "OK"
}

// FILE: another.kt

private val prop = run {
    log("top-level prop")
}

class Foo {
    init {
        log("Foo init")
    }
    val reference: () -> Unit = ::target
}

// FILE: target.kt

private val targetProp = run {
    log("target prop")
}

fun target() {
    log("target")
}
