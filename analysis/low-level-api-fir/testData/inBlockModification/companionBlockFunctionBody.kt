// CHECK_LOCAL_SYMBOL_ID_RESTORATION
// LANGUAGE: +CompanionBlocks +CompanionExtensions

class A {
    companion {
        fun x(): Int {
            val <expr>a</expr> = doSmth("str")
            return a
        }
    }
}

fun doSmth(i: String) = 4
