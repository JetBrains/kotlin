// LANGUAGE: +LateinitVals
// ISSUE: KT-91104
class MyClass

fun f() {
    lateinit val somet<caret>hing: MyClass
}
