// TARGET_BACKEND: JVM
// FILE: 1.kt
fun target(): String = "OK"
val prop: String get() = "OK"

fun bar(f: () -> String): Any = f

inline fun make(crossinline f: () -> String): Any = bar { f() }

inline fun makeFunRef(): Any = ::target

inline fun makePropRef(): Any = ::prop

// FILE: 2.kt
private fun getFunRef() = makeFunRef()

private fun getPropRef() = makePropRef()

private fun getWrappedFun() = make(::target)

private fun getWrappedProp() = make(::prop)

fun box(): String {
    if (getFunRef() !== getFunRef()) return "Stateless function reference was not reused"
    if (getPropRef() !== getPropRef()) return "Stateless property reference was not reused"
    if (getFunRef() === getPropRef()) return "Different references were reused"
    if ((getFunRef() as () -> String)() != "OK") return "Wrong function result"
    if ((getPropRef() as () -> String)() != "OK") return "Wrong property result"

    if (getWrappedFun() !== getWrappedFun()) return "Regenerated wrapper of function reference was not reused"
    if (getWrappedProp() !== getWrappedProp()) return "Regenerated wrapper of property reference was not reused"

    return "OK"
}
