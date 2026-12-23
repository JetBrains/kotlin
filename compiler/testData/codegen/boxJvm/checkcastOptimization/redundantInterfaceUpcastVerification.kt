// TARGET_BACKEND: JVM
// WITH_STDLIB
// WITH_COROUTINES

import kotlin.coroutines.*
import kotlin.reflect.KFunction1

interface IBase {
    fun tag(): String
}

interface ISub : IBase

open class CBase(val name: String) : IBase {
    fun baseMethod(): String = name
    override fun tag(): String = name
}

class CSub1 : CBase("sub1"), ISub
class CSub2 : CBase("sub2"), ISub

@JvmInline
value class BoxedVal(val s: String) : IBase {
    override fun tag(): String = s
}

fun testInterfaceMerges(c: Boolean): String {
    val fromIf: IBase = if (c) CSub1() else CSub2()
    val fromSubIf: ISub = if (c) CSub1() else CSub2()
    val upcastFromSubIf: IBase = fromSubIf
    var mutableIface: IBase = CSub1()
    if (!c) mutableIface = CSub2()
    val fromTry: IBase = try {
        if (c) CSub1() else throw IllegalStateException()
    } catch (e: IllegalStateException) {
        CSub2()
    }
    val fromValueClass: IBase = if (c) BoxedVal("v1") else CSub2()
    return "${fromIf.tag()},${upcastFromSubIf.tag()},${mutableIface.tag()},${fromTry.tag()},${fromValueClass.tag()},${fromIf.toString().isNotEmpty()}"
}

fun takeComparable(c: Comparable<Int>): Int = c.compareTo(10)
fun takeComparableBool(c: Comparable<Boolean>): Int = c.compareTo(true)

fun testBoxedComparable(): Int = takeComparable(10) + takeComparableBool(true)

fun <T> testMultipleBounds(x: T): String where T : CBase, T : ISub {
    return "${x.baseMethod()}:${x.tag()}"
}

fun sampleFn(x: Int): String = "fn:$x"

fun testKFunctionCast(): String {
    val kf: KFunction1<Int, String> = ::sampleFn
    val f: Function1<Int, String> = kf
    return f(3)
}

open class GenericHolder<T>(val value: T)

fun <T> testAnonymousObject(x: T): GenericHolder<T> {
    return object : GenericHolder<T>(x) {}
}

fun testNothing(c: Boolean): IBase {
    val n: Nothing? = null
    return if (c) CSub1() else (n ?: CSub2())
}

suspend fun suspendPoint(): Int = suspendCoroutine { it.resume(1) }

suspend fun testSuspendInterfaceMerge(c: Boolean): String {
    val x: IBase = if (c) CSub1() else CSub2()
    var y: IBase = CSub1()
    val k = suspendPoint()
    if (!c) y = CSub2()
    return "${x.tag()},${y.tag()},$k"
}

fun runSuspend(block: suspend () -> String): String {
    var result = ""
    block.startCoroutine(object : Continuation<String> {
        override val context: CoroutineContext = EmptyCoroutineContext
        override fun resumeWith(r: Result<String>) {
            result = r.getOrThrow()
        }
    })
    return result
}

fun box(): String {
    val iTrue = testInterfaceMerges(true)
    if (iTrue != "sub1,sub1,sub1,sub1,v1,true") return "FAIL iTrue: $iTrue"
    val iFalse = testInterfaceMerges(false)
    if (iFalse != "sub2,sub2,sub2,sub2,sub2,true") return "FAIL iFalse: $iFalse"

    if (testBoxedComparable() != 0) return "FAIL comparable"
    if (testMultipleBounds(CSub1()) != "sub1:sub1") return "FAIL bounds"
    if (testKFunctionCast() != "fn:3") return "FAIL kfun"
    if (testAnonymousObject("ok").value != "ok") return "FAIL anon"
    if (testNothing(true).tag() != "sub1") return "FAIL nothingTrue"
    if (testNothing(false).tag() != "sub2") return "FAIL nothingFalse"

    val sTrue = runSuspend { testSuspendInterfaceMerge(true) }
    if (sTrue != "sub1,sub1,1") return "FAIL sTrue: $sTrue"
    val sFalse = runSuspend { testSuspendInterfaceMerge(false) }
    if (sFalse != "sub2,sub2,1") return "FAIL sFalse: $sFalse"

    return "OK"
}
