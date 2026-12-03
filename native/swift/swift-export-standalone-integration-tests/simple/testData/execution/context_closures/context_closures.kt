// KIND: STANDALONE
// MODULE: ContextClosures
// FILE: context_closures.kt

// Closures that differ only in their context parameters, in one module. Their bridges list the same parameter types,
// so their names have to record the number of context parameters: these closures cast to different Swift types.
//   (ContextA, ContextB, Int, String) -> String          Swift: (ContextA, ContextB, Int32, String) -> String
//   context(ContextA, ContextB) Int.(String) -> String   Swift: ((ContextA, ContextB), Int32, String) -> String

class Context(val name: String)
class ContextA(val name: String)
class ContextB(val name: String)

// Swift implements the closures, Kotlin calls them.

fun callContextBlockA(block: context(ContextA, ContextB) Int.(String) -> String): String =
    context(ContextA("a")) { context(ContextB("b")) { 1.block("s") } }

fun callPlainBlockA(block: (ContextA, ContextB, Int, String) -> String): String =
    block(ContextA("a"), ContextB("b"), 1, "s")

fun callContextBlockC(block: context(Context) (String) -> String): String =
    context(Context("c")) { block("s") }

fun callPlainBlockC(block: (Context, String) -> String): String =
    block(Context("c"), "s")

// Kotlin implements the closures, Swift calls them.

fun contextBlockB(): context(ContextB, ContextA) String.(Int) -> String =
    { number -> "context:" + contextOf<ContextB>().name + contextOf<ContextA>().name + this + number }

fun plainBlockB(): (ContextB, ContextA, String, Int) -> String =
    { b, a, receiver, number -> "plain:" + b.name + a.name + receiver + number }

fun contextBlockD(): context(Context) (Int) -> String =
    { number -> "context:" + contextOf<Context>().name + number }

fun plainBlockD(): (Context, Int) -> String =
    { context, number -> "plain:" + context.name + number }
