// IGNORE_KLIB_RUNTIME_ERRORS_WITH_CUSTOM_FIRST_STAGE: ANY:1.9,2.0
// ^^^ These compilers don't have the PCLA inference enhancements, so member-scope resolution
//     may infer different result types at runtime.
// DIAGNOSTICS: -DEPRECATION -OPT_IN_IS_NOT_ENABLED
// WITH_STDLIB
import kotlin.experimental.ExperimentalTypeInference

interface TestInterface<R> {
    fun emit(r: R)
    fun get(): R
}

@OptIn(ExperimentalTypeInference::class)
fun <R1> build(block: TestInterface<R1>.() -> Unit) {}

fun Any.test() {}
fun Any?.test2() {}

fun box(): String {
    val ret = build {
        emit(1)
        emit(null)
        // Error, resolved to extension on stub receiver
//        get()?.test()
//        get()?.test2()
//        get().test2()
        get()?.hashCode()
        get()?.equals(1)
        val x = get()
        x?.hashCode()
        x?.equals(1)

        if (get() == null) {}
        if (get() === null) {}

        if (x != null) {
            x?.hashCode()
            x?.equals(1)
            x.equals("")
            x.hashCode()
            x.toString()
            // Error, resolved to extension on stub receiver
//            x.test()
//            x?.test2()
//            x.test2()
        }

        if (x == null) {
            x?.hashCode()
            x?.equals(1)
            // x.equals("") // it'd be an error, because here we try to add constraint `Nothing? < Any`
//            x.hashCode()
//            x.toString()
//            x.test()
            // Error, resolved to extension on stub receiver
//            x?.test2()
//            x.test2()
        }

        if (x === null) {
            x?.hashCode()
            x?.equals(1)
            // x.equals("") // it'd be an error, because here we try to add constraint `Nothing? < Any`
//            x.hashCode()
//            x.toString()
//            x.test()
            // Error, resolved to extension on stub receiver
//            x?.test2()
//            x.test2()
        }

        ""
    }

    return "OK"
}
