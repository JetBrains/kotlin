// LANGUAGE: +RichErrors
// ISSUE: KT-93091

error object MyError

interface Inv<T>

interface Rec<T : Inv<T | MyError>> {
    fun foo(): T
}

class Impl : Inv<Impl | MyError>

object RecImpl : Rec<Impl> {
    override fun foo(): Impl = Impl()
}

fun test(x: Rec<*>) = x.foo()

fun box(): String = if (test(RecImpl) is Impl) "OK" else "Fail"
