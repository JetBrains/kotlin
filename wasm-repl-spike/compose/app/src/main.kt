@file:OptIn(kotlin.wasm.ExperimentalWasmInterop::class)

// Minimal Compose milestone: a runtime-only composition (no UI toolkit,
// no skiko) driven from JS. The Harness OBJECT is the defvar state
// holder — the live SlotTable (remembered values), the Recomposer and
// the frame clock all survive the app's own redefinitions via adoption.
// App bodies swap through the slots; the group keys the compose
// compiler derives decide whether remembered state maps to the same
// slots across a body edit — the Live Edit hard problem, observable here.
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.key
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Applier
import androidx.compose.runtime.AbstractApplier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.wasm.WasmExport

// the applier's node: composition content is rendered into a text log
class LogNode

class LogApplier : AbstractApplier<LogNode>(LogNode()) {
    override fun insertTopDown(index: Int, instance: LogNode) {}
    override fun insertBottomUp(index: Int, instance: LogNode) {}
    override fun remove(index: Int, count: Int) {}
    override fun move(from: Int, to: Int, count: Int) {}
    override fun onClear() {}
}

object Harness {
    val frameClock = BroadcastFrameClock()
    val scope = CoroutineScope(Dispatchers.Unconfined + frameClock)
    val revision = mutableStateOf(0)             // __hot_invalidate bumps this
    val observed = mutableStateOf("<unset>")     // App renders into here
    var rememberedRef: androidx.compose.runtime.MutableState<Int>? = null

    /** the benchmarks below create fresh compositions against the SAME
     *  recomposer — expose the private one + the frame driver for reuse */
    val recomposerForReuse get() = recomposer

    private val recomposer = Recomposer(scope.coroutineContext)
    private val composition = Composition(LogApplier(), recomposer)

    init {
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        composition.setContent { App() }
    }

    private var frameTime = 0L
    fun frame() {
        frameClock.sendFrame(++frameTime)  // resumes awaiting recomposition
    }
}

var rendered = ""

@Composable
fun App() {
    // the revision read puts the root scope in the invalidation set:
    // bumping it (via __hot_invalidate) recomposes, running the NEW body
    val r = Harness.revision.value
    val n = remember { androidx.compose.runtime.mutableStateOf(0).also { Harness.rememberedRef = it } }
    rendered = "render#${r}: remembered=${n.value}"
    Harness.observed.value = rendered
}

@WasmExport("boot")
fun boot(): Int {
    Harness.frame()   // run the initial composition
    return Harness.revision.value
}

@WasmExport("bumpRemembered")
fun bumpRemembered(): Int {
    val ref = Harness.rememberedRef ?: return -1
    ref.value += 1       // normal state change: recomposition, body unchanged
    Harness.frame()
    return ref.value
}

@WasmExport("readRendered")
fun readRendered(): String = Harness.observed.value

@WasmExport("__hot_invalidate")
fun hotInvalidate(): Int {
    Harness.revision.value += 1
    Harness.frame()
    return Harness.revision.value
}

@WasmExport("bumpLoop")
fun bumpLoop(n: Int): Int {
    var r = 0
    var i = 0
    while (i < n) { r = bumpRemembered(); i++ }
    return r
}

@WasmExport("invLoop")
fun invLoop(n: Int): Int {
    val inv = ::hotInvalidate
    var r = 0
    var i = 0
    while (i < n) { r = inv(); i++ }
    return r
}

// -----------------------------------------------------------------------
// The extended benchmark suite: one in-wasm loop per COMPOSE PATH, so the
// JS crossing amortizes away (the original two recomposition benchmarks
// stay untouched above).
// -----------------------------------------------------------------------

// 1. pure state READ through the erased channel (itable dispatch + box)
private val roState = mutableStateOf(41)

@WasmExport("stateReadLoop")
fun stateReadLoop(n: Int): Int {
    var acc = 0
    var i = 0
    while (i < n) { acc += roState.value; i++ }
    return acc
}

// 2. state WRITE with no observers (snapshot bookkeeping, no recomposition)
private val woState = mutableStateOf(0)

@WasmExport("stateWriteLoop")
fun stateWriteLoop(n: Int): Int {
    var i = 0
    while (i < n) { woState.value = i; i++ }
    return woState.value
}

// 3. snapshot TRANSACTION (take + apply, invalidation merging)
private val snapState = mutableStateOf(0)

@WasmExport("snapshotTxLoop")
fun snapshotTxLoop(n: Int): Int {
    var i = 0
    while (i < n) { Snapshot.withMutableSnapshot { snapState.value = i }; i++ }
    return snapState.value
}

// 4. WIDE recomposition: 10 key'd remembers + a CompositionLocal read
private val LocalProbe = staticCompositionLocalOf { 7 }

private object WideHarness {
    val frameClock = BroadcastFrameClock()
    val scope = CoroutineScope(Dispatchers.Unconfined + frameClock)
    val revision = mutableStateOf(0)
    var probe = 0

    private val recomposer = Recomposer(scope.coroutineContext)
    private val composition = Composition(LogApplier(), recomposer)

    init {
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        composition.setContent { CompositionLocalProvider(LocalProbe provides 7) { WideApp() } }
    }

    private var frameTime = 0L
    fun frame() = frameClock.sendFrame(++frameTime)
}

@Composable
private fun WideApp() {
    val r = WideHarness.revision.value
    val p = LocalProbe.current
    val m0 = remember(r) { r }
    val m1 = remember(r) { r + 1 }
    val m2 = remember(r) { r + 2 }
    val m3 = remember(r) { r + 3 }
    val m4 = remember(r) { r + 4 }
    val m5 = remember(r) { r + 5 }
    val m6 = remember(r) { r + 6 }
    val m7 = remember(r) { r + 7 }
    val m8 = remember(r) { r + 8 }
    val m9 = remember(r) { r + 9 }
    WideHarness.probe = m0 + m1 + m2 + m3 + m4 + m5 + m6 + m7 + m8 + m9 + p
}

@WasmExport("wideRecomposeLoop")
fun wideRecomposeLoop(n: Int): Int {
    var i = 0
    while (i < n) { WideHarness.revision.value += 1; WideHarness.frame(); i++ }
    return WideHarness.revision.value
}

// 5. STRUCTURAL recomposition: a group count that toggles 0..3 per frame
//    — the slot table creates/disposes key() groups every recomposition
//    (emit/ComposeNode are not public API in runtime 1.9.4, so this is
//    the group-level structural diff, without applier node inserts)
private object StructHarness {
    val frameClock = BroadcastFrameClock()
    val scope = CoroutineScope(Dispatchers.Unconfined + frameClock)
    val revision = mutableStateOf(0)
    var probe = 0

    private val recomposer = Recomposer(scope.coroutineContext)
    private val composition = Composition(LogApplier(), recomposer)

    init {
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        composition.setContent { StructApp() }
    }

    private var frameTime = 0L
    fun frame() = frameClock.sendFrame(++frameTime)
}

@Composable
private fun StructApp() {
    val r = StructHarness.revision.value
    val count = r % 4
    var acc = 0
    var i = 0
    while (i < count) {
        key(i) { acc += remember { i + 1 } }
        i++
    }
    StructHarness.probe = acc + remember(count) { count }
}

@WasmExport("structuralRecomposeLoop")
fun structuralRecomposeLoop(n: Int): Int {
    var i = 0
    while (i < n) { StructHarness.revision.value += 1; StructHarness.frame(); i++ }
    return StructHarness.probe
}

// 6. composition LIFECYCLE: fresh Composition + setContent + apply +
//    dispose against the shared recomposer, per iteration
@WasmExport("freshCompositionLoop")
fun freshCompositionLoop(n: Int): Int {
    var i = 0
    while (i < n) {
        val c = Composition(LogApplier(), Harness.recomposerForReuse)
        c.setContent { App() }
        Harness.frame()
        c.dispose()
        c.dispose()
        i++
    }
    return n
}
