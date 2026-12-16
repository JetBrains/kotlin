// KIND: STANDALONE
// FREE_COMPILER_ARGS: -opt-in=kotlin.native.internal.InternalForKotlinNative -Xbinary=swiftExportDynamicRuntimeExtensions=true
// The no-op GC never collects anything, so released objects stay reachable through the tracking weak reference.
// IGNORE_NATIVE: gcType=NOOP
// MODULE: DynamicWrappers
// FILE: dynamicWrappers.kt
@file:OptIn(kotlin.experimental.ExperimentalNativeApi::class, kotlin.native.runtime.NativeRuntimeApi::class)

import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC

open class Base {
    // Final, so its Swift wrapper calls Kotlin the same way from any Swift class.
    fun tag(): String = whoAmI()

    internal open fun whoAmI(): String = "Base"

    open fun kind(): String = "Base"
}

open class Middle : Base() {
    override fun whoAmI(): String = "Middle"
}

interface Marker

private open class Hidden : Base() {
    override fun whoAmI(): String = "Hidden"

    override fun kind(): String = "hidden kind"
}

private class HiddenChild : Hidden() {
    override fun whoAmI(): String = "HiddenChild"
}

private class HiddenUnderMiddle : Middle() {
    override fun whoAmI(): String = "HiddenUnderMiddle"
}

// Only `Any` above it: keeps the existential wrapper.
private class HiddenRoot : Marker

// Crosses for the first time from many threads at once.
private class HiddenRacer : Base() {
    override fun whoAmI(): String = "HiddenRacer"
}

private var tracked: WeakReference<Any>? = null
private var held: Any? = null

private fun <T : Any> track(value: T): T = value.also { tracked = WeakReference(it) }

fun makeHidden(): Base = track(Hidden())

fun makeHiddenChild(): Base = track(HiddenChild())

fun makeHiddenUnderMiddle(): Middle = track(HiddenUnderMiddle())

fun makeHiddenAsAny(): Any = track(Hidden())

fun makeHiddenRoot(): Marker = track(HiddenRoot())

fun makeHiddenRacer(): Base = HiddenRacer()

fun holdHidden() {
    held = track(Hidden())
}

fun heldAsBase(): Base = held as Base

fun heldAsAny(): Any = held!!

fun isHeld(base: Base): Boolean = base === held

fun dropHeld() {
    held = null
}

fun identity(base: Base): Base = base

// Interfaces a hidden class adds over its exported superclass.

interface Named {
    val name: String
}

interface Greeter {
    fun greet(name: String): String
    val greeting: String
    var volume: Int
}

interface LoudGreeter : Greeter {
    fun shout(name: String): String
}

open class Speaker : Named {
    override val name: String get() = "speaker"
}

private class HiddenGreeter : Speaker(), LoudGreeter {
    override fun greet(name: String): String = "$greeting, $name"
    override val greeting: String get() = "Hello"
    override var volume: Int = 1
    override fun shout(name: String): String = greet(name).uppercase() + "!".repeat(volume)
}

fun makeHiddenGreeter(): Speaker = HiddenGreeter()

fun makeGreeter(): Greeter = HiddenGreeter()

fun makeLoudGreeter(): LoudGreeter = HiddenGreeter()

fun makeAnonymousGreeter(): Greeter = object : Speaker(), Greeter {
    override fun greet(name: String): String = "Hi, $name"
    override val greeting: String get() = "Hi"
    override var volume: Int = 0
}

fun greetThroughKotlin(greeter: Greeter, name: String): String = greeter.greet(name)

fun volumeOf(greeter: Greeter): Int = greeter.volume

private var heldGreeter: Greeter? = null

fun holdGreeter() {
    heldGreeter = HiddenGreeter()
}

fun heldGreeterAsGreeter(): Greeter = heldGreeter!!

fun heldGreeterAsSpeaker(): Speaker = heldGreeter as Speaker

fun dropGreeter() {
    heldGreeter = null
}

// Local classes, two of them with the same name.

fun makeLocal(): Base {
    class Local : Base() {
        override fun whoAmI(): String = "Local in makeLocal"
    }
    return Local()
}

fun makeOtherLocal(): Base {
    class Local : Base() {
        override fun whoAmI(): String = "Local in makeOtherLocal"
    }
    return Local()
}

// Two hidden classes whose names become the same Swift name, `Twin_Name`.

private class Twin_Name : Base() {
    override fun whoAmI(): String = "Twin_Name"
}

private class Twin {
    class Name : Base() {
        override fun whoAmI(): String = "Twin.Name"
    }
}

fun makeTwinName(): Base = Twin_Name()

fun makeNestedTwinName(): Base = Twin.Name()

// An enum class is exported as a Swift enum, not as a class. `kotlin.Enum` is exported as a class, since `squareAsEnum`
// mentions it, so the enum class and its entry with a body get wrappers made under `kotlin.Enum`'s.

interface Shape {
    fun corners(): Int
}

enum class Figure : Shape {
    SQUARE {
        override fun corners(): Int = 4
    },
    CIRCLE;

    override fun corners(): Int = 0
}

fun squareAsShape(): Shape = Figure.SQUARE

fun squareAsEnum(): Enum<*> = Figure.SQUARE

fun circleAsShape(): Shape = Figure.CIRCLE

// A sealed interface: the hidden inheritor becomes `.unknown`.
sealed interface Token {
    fun text(): String
}

class Word(val value: String) : Token {
    override fun text(): String = value
}

private class HiddenToken : Base(), Token {
    override fun text(): String = "hidden"
}

fun makeHiddenToken(): Token = HiddenToken()

// The same member through two interfaces, and an interface reached through two others.
interface Left {
    fun side(): String
}

interface Right {
    fun side(): String
}

interface Top {
    fun top(): String
}

interface TopLeft : Top

interface TopRight : Top

private class HiddenDiamond : Base(), Left, Right, TopLeft, TopRight {
    override fun side(): String = "both"
    override fun top(): String = "top"
}

fun makeLeft(): Left = HiddenDiamond()

// Members of an exported class that a hidden class overrides, called through the wrapper made for it.

abstract class Callback {
    abstract fun onEvent(): String
    open fun describe(): String = "Callback"
    open val label: String get() = "callback"
    abstract val priority: Int
}

private class HiddenCallback : Callback() {
    override fun onEvent(): String = "hidden event"
    override fun describe(): String = "HiddenCallback"
    override val label: String get() = "hidden"
    override val priority: Int get() = 7
}

private open class HiddenCallbackBase : Callback() {
    override fun onEvent(): String = "base event"
    override val priority: Int get() = 1
}

private class HiddenCallbackChild : HiddenCallbackBase() {
    override fun onEvent(): String = "child event"
}

fun makeHiddenCallback(): Callback = HiddenCallback()

fun makeHiddenCallbackChild(): Callback = HiddenCallbackChild()

fun makeAnonymousCallback(): Callback = object : Callback() {
    override fun onEvent(): String = "anonymous event"
    override val priority: Int get() = 3
}

fun eventThroughKotlin(callback: Callback): String = callback.onEvent()

fun isTrackedAlive(): Boolean {
    // The first one is for the initial cleanup and for running the finalizers,
    // second to cleanup after the previous finalizers,
    // and a third one for good measure.
    repeat(3) { GC.collect() }
    return tracked?.get() != null
}
