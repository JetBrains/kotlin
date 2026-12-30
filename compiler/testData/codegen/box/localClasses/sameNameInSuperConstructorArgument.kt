// ISSUE: KT-84623

open class Parent(val arg: String)

fun make(flag: Boolean) = object : Parent(if (flag) {
    class Local {
        fun get() = "O"
    }
    Local().get()
} else {
    class Local {
        fun get() = "K"
    }
    Local().get()
}) {}

fun box(): String = make(true).arg + make(false).arg
