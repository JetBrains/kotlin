// KIND: STANDALONE
// FREE_COMPILER_ARGS: -Xbinary=swiftExportDynamicRuntimeExtensions=true
// MODULE: Main
// FILE: dynamicWrappers.kt

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

open class Service

interface AsyncGreeter {
    suspend fun greet(name: String): String
}

// Hidden, so its wrapper is made at runtime, and borrows `AsyncGreeter`'s conformances.
private class HiddenAsyncGreeter : Service(), AsyncGreeter {
    override suspend fun greet(name: String): String {
        delay(10L)
        return "Hello, $name"
    }
}

fun makeAsyncGreeter(): AsyncGreeter = HiddenAsyncGreeter()

fun makeService(): Service = HiddenAsyncGreeter()

suspend fun greetThroughKotlin(greeter: AsyncGreeter, name: String): String = greeter.greet(name)

open class Source

// A flow the runtime fabricates a wrapper for: `Flow` and its Swift support protocols get borrowed together.
private class NumberSource : Source(), Flow<Int> {
    override suspend fun collect(collector: FlowCollector<Int>) {
        for (i in 1..3) {
            collector.emit(i)
        }
    }
}

fun makeNumberFlow(): Flow<Int> = NumberSource()

fun makeNumberSource(): Source = NumberSource()

// Suspending members of an exported class that a hidden class overrides.
abstract class AsyncCallback {
    abstract suspend fun onEvent(): String
    open suspend fun describe(): String = "AsyncCallback"
}

private class HiddenAsyncCallback : AsyncCallback() {
    override suspend fun onEvent(): String {
        delay(10L)
        return "hidden async event"
    }

    override suspend fun describe(): String = "HiddenAsyncCallback"
}

fun makeHiddenAsyncCallback(): AsyncCallback = HiddenAsyncCallback()
