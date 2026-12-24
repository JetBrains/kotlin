// LANGUAGE: +LateinitVals
// FILE: test.kt

class A {
    lateinit val prop: String
}

fun box() {
    val a = A()
    a.prop = "a"
    try {
        a.prop = "b"
    } catch (e: Throwable) {
        "caught"
    }
}

// EXPECTATIONS JVM
// test.kt:9 box
// test.kt:4 <init>
// test.kt:9 box
// test.kt:10 box
// test.kt:5 setProp
// test.kt:11 box
// test.kt:12 box
// test.kt:5 setProp
// test.kt:14 box
// test.kt:16 box

// EXPECTATIONS NATIVE
// test.kt:9 box
// test.kt:4 <init>
// test.kt:4 <init>
// test.kt:6 <init>
// test.kt:9 box
// test.kt:10 box
// test.kt:5 <set-prop>
// test.kt:5 <set-prop>
// test.kt:10 box
// test.kt:12 box
// test.kt:5 <set-prop>
// test.kt:5 <set-prop>

// EXPECTATIONS JS_IR
// test.kt:9 box
// test.kt:4 <init>
// test.kt:10 box
// test.kt:12 box
// test.kt:13 box
// test.kt:16 box

// EXPECTATIONS JS_IR_ES6
// test.kt:9 box
// test.kt:10 box
// test.kt:12 box
// test.kt:13 box
// test.kt:16 box

// EXPECTATIONS WASM_JS
// test.kt:9 $box (12)
// test.kt:4 $A.<init> (0)
// test.kt:6 $A.<init> (1)
// test.kt:10 $box (4, 13, 6)
// test.kt:12 $box (8, 17, 10)
// test.kt:13 $box (13)
// test.kt:14 $box (8)
// test.kt:16 $box (1)
