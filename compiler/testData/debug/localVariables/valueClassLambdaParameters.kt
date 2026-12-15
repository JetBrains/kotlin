// TARGET_BACKEND: JVM
// WITH_STDLIB
// FILE: test.kt

// The parameters and receivers of inlined lambdas and of suspend lambdas hold the underlying values of inline classes
@JvmInline
value class IntHolder(val value: Int)

fun use(a: Any?) {}

suspend fun h() {}

suspend fun callSuspend(c: suspend (IntHolder) -> Unit) = c(IntHolder(5))

suspend fun callSuspendWithReceiver(c: suspend UInt.(IntHolder) -> Unit) = 6u.c(IntHolder(7))

fun inlined() {
    IntHolder(1).let { use(it) }
    2u.run { use(this) }
}

suspend fun box() {
    inlined()
    callSuspend { p -> h(); use(p) }
    callSuspendWithReceiver { q -> h(); use(this); use(q) }
    val stored: suspend UInt.(IntHolder) -> Unit = { r -> h(); use(this); use(r) }
    callSuspendWithReceiver(stored)
}

// EXPECTATIONS JVM +USE_INLINE_SCOPES_NUMBERS
// test.kt:22 box: $completion:kotlin.coroutines.Continuation=Generated_Box_MainKt$main$1
// test.kt:23 box: $completion:kotlin.coroutines.Continuation=Generated_Box_MainKt$main$1, $continuation:kotlin.coroutines.Continuation=TestKt$box$1, $result:java.lang.Object=null
// test.kt:18 inlined:
// fake.kt:1 inlined: $v$c$IntHolder$$it\1:int=1:int
// test.kt:18 inlined: $v$c$IntHolder$$it\1:int=1:int, $i$a$-let-TestKt$inlined$1\1\18\0:int=0:int
// test.kt:18 inlined: $v$c$IntHolder$$it\1:int=1:int, $i$a$-let-TestKt$inlined$1\1\18\0:int=0:int
// test.kt:9 use: a:java.lang.Object=IntHolder
// test.kt:18 inlined:
// test.kt:19 inlined:
// fake.kt:1 inlined: $v$c$kotlin$_UInt$$$this$inlined_u24lambda_u241\2:int=2:int
// test.kt:19 inlined: $v$c$kotlin$_UInt$$$this$inlined_u24lambda_u241\2:int=2:int, $i$a$-run-TestKt$inlined$2\2\19\0:int=0:int
// test.kt:9 use: a:java.lang.Object=kotlin.UInt
// test.kt:19 inlined:
// test.kt:20 inlined:
// test.kt:24 box: $completion:kotlin.coroutines.Continuation=Generated_Box_MainKt$main$1, $continuation:kotlin.coroutines.Continuation=TestKt$box$1, $result:java.lang.Object=null
// test.kt:13 callSuspend: c:kotlin.jvm.functions.Function2=TestKt$box$2, $completion:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:13 callSuspend: c:kotlin.jvm.functions.Function2=TestKt$box$2, $completion:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:-1 invoke-xITOONw: $v$c$IntHolder$$p1:int=5:int, p2:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:24 invokeSuspend: $result:java.lang.Object=kotlin.Unit
// test.kt:11 h: $completion:kotlin.coroutines.Continuation=TestKt$box$2
// test.kt:24 invokeSuspend: $result:java.lang.Object=kotlin.Unit, $v$c$IntHolder$$p:int=5:int
// test.kt:24 invokeSuspend: $result:java.lang.Object=kotlin.Unit, $v$c$IntHolder$$p:int=5:int
// test.kt:9 use: a:java.lang.Object=IntHolder
// test.kt:24 invokeSuspend: $result:java.lang.Object=kotlin.Unit, $v$c$IntHolder$$p:int=5:int
// test.kt:-1 invoke-xITOONw: $v$c$IntHolder$$p1:int=5:int, p2:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:13 callSuspend: c:kotlin.jvm.functions.Function2=TestKt$box$2, $completion:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:24 box: $completion:kotlin.coroutines.Continuation=Generated_Box_MainKt$main$1, $continuation:kotlin.coroutines.Continuation=TestKt$box$1, $result:java.lang.Object=null
// test.kt:25 box: $completion:kotlin.coroutines.Continuation=Generated_Box_MainKt$main$1, $continuation:kotlin.coroutines.Continuation=TestKt$box$1, $result:java.lang.Object=null
// test.kt:15 callSuspendWithReceiver: c:kotlin.jvm.functions.Function3=TestKt$box$3, $completion:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:15 callSuspendWithReceiver: c:kotlin.jvm.functions.Function3=TestKt$box$3, $completion:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:25 invokeSuspend: $result:java.lang.Object=kotlin.Unit
// test.kt:11 h: $completion:kotlin.coroutines.Continuation=TestKt$box$3
// test.kt:25 invokeSuspend: $result:java.lang.Object=kotlin.Unit, $v$c$kotlin$_UInt$$$this$callSuspendWithReceiver:int=6:int, $v$c$IntHolder$$q:int=7:int
// test.kt:9 use: a:java.lang.Object=kotlin.UInt
// test.kt:25 invokeSuspend: $result:java.lang.Object=kotlin.Unit, $v$c$kotlin$_UInt$$$this$callSuspendWithReceiver:int=6:int, $v$c$IntHolder$$q:int=7:int
// test.kt:25 invokeSuspend: $result:java.lang.Object=kotlin.Unit, $v$c$kotlin$_UInt$$$this$callSuspendWithReceiver:int=6:int, $v$c$IntHolder$$q:int=7:int
// test.kt:9 use: a:java.lang.Object=IntHolder
// test.kt:25 invokeSuspend: $result:java.lang.Object=kotlin.Unit, $v$c$kotlin$_UInt$$$this$callSuspendWithReceiver:int=6:int, $v$c$IntHolder$$q:int=7:int
// test.kt:-1 invoke-iJRGAgA: $v$c$kotlin$_UInt$$p1:int=6:int, $v$c$IntHolder$$p2:int=7:int, p3:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:15 callSuspendWithReceiver: c:kotlin.jvm.functions.Function3=TestKt$box$3, $completion:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:25 box: $completion:kotlin.coroutines.Continuation=Generated_Box_MainKt$main$1, $continuation:kotlin.coroutines.Continuation=TestKt$box$1, $result:java.lang.Object=null
// test.kt:26 box: $completion:kotlin.coroutines.Continuation=Generated_Box_MainKt$main$1, $continuation:kotlin.coroutines.Continuation=TestKt$box$1, $result:java.lang.Object=null
// test.kt:27 box: $completion:kotlin.coroutines.Continuation=Generated_Box_MainKt$main$1, $continuation:kotlin.coroutines.Continuation=TestKt$box$1, $result:java.lang.Object=null, stored:kotlin.jvm.functions.Function3=TestKt$box$stored$1
// test.kt:15 callSuspendWithReceiver: c:kotlin.jvm.functions.Function3=TestKt$box$stored$1, $completion:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:15 callSuspendWithReceiver: c:kotlin.jvm.functions.Function3=TestKt$box$stored$1, $completion:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:26 invokeSuspend: $result:java.lang.Object=kotlin.Unit
// test.kt:11 h: $completion:kotlin.coroutines.Continuation=TestKt$box$stored$1
// test.kt:26 invokeSuspend: $result:java.lang.Object=kotlin.Unit, $v$c$kotlin$_UInt$$$receiver:int=6:int, $v$c$IntHolder$$r:int=7:int
// test.kt:9 use: a:java.lang.Object=kotlin.UInt
// test.kt:26 invokeSuspend: $result:java.lang.Object=kotlin.Unit, $v$c$kotlin$_UInt$$$receiver:int=6:int, $v$c$IntHolder$$r:int=7:int
// test.kt:26 invokeSuspend: $result:java.lang.Object=kotlin.Unit, $v$c$kotlin$_UInt$$$receiver:int=6:int, $v$c$IntHolder$$r:int=7:int
// test.kt:9 use: a:java.lang.Object=IntHolder
// test.kt:26 invokeSuspend: $result:java.lang.Object=kotlin.Unit, $v$c$kotlin$_UInt$$$receiver:int=6:int, $v$c$IntHolder$$r:int=7:int
// test.kt:-1 invoke-iJRGAgA: $v$c$kotlin$_UInt$$p1:int=6:int, $v$c$IntHolder$$p2:int=7:int, p3:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:15 callSuspendWithReceiver: c:kotlin.jvm.functions.Function3=TestKt$box$stored$1, $completion:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:27 box: $completion:kotlin.coroutines.Continuation=Generated_Box_MainKt$main$1, $continuation:kotlin.coroutines.Continuation=TestKt$box$1, $result:java.lang.Object=null, stored:kotlin.jvm.functions.Function3=TestKt$box$stored$1
// test.kt:28 box: $completion:kotlin.coroutines.Continuation=Generated_Box_MainKt$main$1, $continuation:kotlin.coroutines.Continuation=TestKt$box$1, $result:java.lang.Object=null, stored:kotlin.jvm.functions.Function3=TestKt$box$stored$1

// EXPECTATIONS JVM
// test.kt:22 box: $completion:kotlin.coroutines.Continuation=Generated_Box_MainKt$main$1
// test.kt:23 box: $completion:kotlin.coroutines.Continuation=Generated_Box_MainKt$main$1, $continuation:kotlin.coroutines.Continuation=TestKt$box$1, $result:java.lang.Object=null
// test.kt:18 inlined:
// fake.kt:1 inlined: $v$c$IntHolder$$it:int=1:int
// test.kt:18 inlined: $v$c$IntHolder$$it:int=1:int, $i$a$-let-TestKt$inlined$1:int=0:int
// test.kt:18 inlined: $v$c$IntHolder$$it:int=1:int, $i$a$-let-TestKt$inlined$1:int=0:int
// test.kt:9 use: a:java.lang.Object=IntHolder
// test.kt:18 inlined:
// test.kt:19 inlined:
// fake.kt:1 inlined: $v$c$kotlin$_UInt$$$this$inlined_u24lambda_u241:int=2:int
// test.kt:19 inlined: $v$c$kotlin$_UInt$$$this$inlined_u24lambda_u241:int=2:int, $i$a$-run-TestKt$inlined$2:int=0:int
// test.kt:9 use: a:java.lang.Object=kotlin.UInt
// test.kt:19 inlined:
// test.kt:20 inlined:
// test.kt:24 box: $completion:kotlin.coroutines.Continuation=Generated_Box_MainKt$main$1, $continuation:kotlin.coroutines.Continuation=TestKt$box$1, $result:java.lang.Object=null
// test.kt:13 callSuspend: c:kotlin.jvm.functions.Function2=TestKt$box$2, $completion:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:13 callSuspend: c:kotlin.jvm.functions.Function2=TestKt$box$2, $completion:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:-1 invoke-xITOONw: $v$c$IntHolder$$p1:int=5:int, p2:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:24 invokeSuspend: $result:java.lang.Object=kotlin.Unit
// test.kt:11 h: $completion:kotlin.coroutines.Continuation=TestKt$box$2
// test.kt:24 invokeSuspend: $result:java.lang.Object=kotlin.Unit, $v$c$IntHolder$$p:int=5:int
// test.kt:24 invokeSuspend: $result:java.lang.Object=kotlin.Unit, $v$c$IntHolder$$p:int=5:int
// test.kt:9 use: a:java.lang.Object=IntHolder
// test.kt:24 invokeSuspend: $result:java.lang.Object=kotlin.Unit, $v$c$IntHolder$$p:int=5:int
// test.kt:-1 invoke-xITOONw: $v$c$IntHolder$$p1:int=5:int, p2:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:13 callSuspend: c:kotlin.jvm.functions.Function2=TestKt$box$2, $completion:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:24 box: $completion:kotlin.coroutines.Continuation=Generated_Box_MainKt$main$1, $continuation:kotlin.coroutines.Continuation=TestKt$box$1, $result:java.lang.Object=null
// test.kt:25 box: $completion:kotlin.coroutines.Continuation=Generated_Box_MainKt$main$1, $continuation:kotlin.coroutines.Continuation=TestKt$box$1, $result:java.lang.Object=null
// test.kt:15 callSuspendWithReceiver: c:kotlin.jvm.functions.Function3=TestKt$box$3, $completion:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:15 callSuspendWithReceiver: c:kotlin.jvm.functions.Function3=TestKt$box$3, $completion:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:25 invokeSuspend: $result:java.lang.Object=kotlin.Unit
// test.kt:11 h: $completion:kotlin.coroutines.Continuation=TestKt$box$3
// test.kt:25 invokeSuspend: $result:java.lang.Object=kotlin.Unit, $v$c$kotlin$_UInt$$$this$callSuspendWithReceiver:int=6:int, $v$c$IntHolder$$q:int=7:int
// test.kt:9 use: a:java.lang.Object=kotlin.UInt
// test.kt:25 invokeSuspend: $result:java.lang.Object=kotlin.Unit, $v$c$kotlin$_UInt$$$this$callSuspendWithReceiver:int=6:int, $v$c$IntHolder$$q:int=7:int
// test.kt:25 invokeSuspend: $result:java.lang.Object=kotlin.Unit, $v$c$kotlin$_UInt$$$this$callSuspendWithReceiver:int=6:int, $v$c$IntHolder$$q:int=7:int
// test.kt:9 use: a:java.lang.Object=IntHolder
// test.kt:25 invokeSuspend: $result:java.lang.Object=kotlin.Unit, $v$c$kotlin$_UInt$$$this$callSuspendWithReceiver:int=6:int, $v$c$IntHolder$$q:int=7:int
// test.kt:-1 invoke-iJRGAgA: $v$c$kotlin$_UInt$$p1:int=6:int, $v$c$IntHolder$$p2:int=7:int, p3:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:15 callSuspendWithReceiver: c:kotlin.jvm.functions.Function3=TestKt$box$3, $completion:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:25 box: $completion:kotlin.coroutines.Continuation=Generated_Box_MainKt$main$1, $continuation:kotlin.coroutines.Continuation=TestKt$box$1, $result:java.lang.Object=null
// test.kt:26 box: $completion:kotlin.coroutines.Continuation=Generated_Box_MainKt$main$1, $continuation:kotlin.coroutines.Continuation=TestKt$box$1, $result:java.lang.Object=null
// test.kt:27 box: $completion:kotlin.coroutines.Continuation=Generated_Box_MainKt$main$1, $continuation:kotlin.coroutines.Continuation=TestKt$box$1, $result:java.lang.Object=null, stored:kotlin.jvm.functions.Function3=TestKt$box$stored$1
// test.kt:15 callSuspendWithReceiver: c:kotlin.jvm.functions.Function3=TestKt$box$stored$1, $completion:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:15 callSuspendWithReceiver: c:kotlin.jvm.functions.Function3=TestKt$box$stored$1, $completion:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:26 invokeSuspend: $result:java.lang.Object=kotlin.Unit
// test.kt:11 h: $completion:kotlin.coroutines.Continuation=TestKt$box$stored$1
// test.kt:26 invokeSuspend: $result:java.lang.Object=kotlin.Unit, $v$c$kotlin$_UInt$$$receiver:int=6:int, $v$c$IntHolder$$r:int=7:int
// test.kt:9 use: a:java.lang.Object=kotlin.UInt
// test.kt:26 invokeSuspend: $result:java.lang.Object=kotlin.Unit, $v$c$kotlin$_UInt$$$receiver:int=6:int, $v$c$IntHolder$$r:int=7:int
// test.kt:26 invokeSuspend: $result:java.lang.Object=kotlin.Unit, $v$c$kotlin$_UInt$$$receiver:int=6:int, $v$c$IntHolder$$r:int=7:int
// test.kt:9 use: a:java.lang.Object=IntHolder
// test.kt:26 invokeSuspend: $result:java.lang.Object=kotlin.Unit, $v$c$kotlin$_UInt$$$receiver:int=6:int, $v$c$IntHolder$$r:int=7:int
// test.kt:-1 invoke-iJRGAgA: $v$c$kotlin$_UInt$$p1:int=6:int, $v$c$IntHolder$$p2:int=7:int, p3:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:15 callSuspendWithReceiver: c:kotlin.jvm.functions.Function3=TestKt$box$stored$1, $completion:kotlin.coroutines.Continuation=TestKt$box$1
// test.kt:27 box: $completion:kotlin.coroutines.Continuation=Generated_Box_MainKt$main$1, $continuation:kotlin.coroutines.Continuation=TestKt$box$1, $result:java.lang.Object=null, stored:kotlin.jvm.functions.Function3=TestKt$box$stored$1
// test.kt:28 box: $completion:kotlin.coroutines.Continuation=Generated_Box_MainKt$main$1, $continuation:kotlin.coroutines.Continuation=TestKt$box$1, $result:java.lang.Object=null, stored:kotlin.jvm.functions.Function3=TestKt$box$stored$1
