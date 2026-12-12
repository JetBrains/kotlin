// TARGET_BACKEND: NATIVE
// ^^^ TODO(KT-91417): Support other backends as well.
// NATIVE_STANDALONE
// DISABLE_NATIVE: cacheMode=STATIC_EVERYWHERE
// DISABLE_NATIVE: cacheMode=INCREMENTAL_PER_FILE
// SKIP_IR_DESERIALIZATION_CHECKS
// LANGUAGE: +CompanionBlocks +CompanionExtensions

// ISSUE: KT-91417
// Both `A` and `B` declare the same top-level properties in the same package.
// The declarations from the library that comes first in the list of dependencies of `main` should be used.
// This is true for any place where a property is read: in `main`, in `A` and in `B`.

// MODULE: A
// FILE: lib.kt
package lib

val valWithInitializer: String = "A"
fun readValWithInitializerInA(): String = valWithInitializer

val valWithGetter: String get() = "A"
fun readValWithGetterInA(): String = valWithGetter

var varWithSetter: String = "A"
    set(value) { field = "A:$value" }
fun readVarWithSetterInA(): String = varWithSetter

val String.extensionVal: String get() = "A:$this"
fun readExtensionValInA(receiver: String): String = receiver.extensionVal

context(c: Int)
val valWithContext: String get() = "A:$c"
context(_: Int)
fun readValWithContextInA(): String = valWithContext

context(c: Int)
val String.extensionValWithContext: String get() = "A:$c:$this"
context(_: Int)
fun readExtensionValWithContextInA(receiver: String): String = receiver.extensionValWithContext

companion val String.companionExtensionValWithInitializer: String = "A"
fun readCompanionExtensionValWithInitializerInA(): String = String.companionExtensionValWithInitializer

companion val String.companionExtensionValWithGetter: String get() = "A"
fun readCompanionExtensionValWithGetterInA(): String = String.companionExtensionValWithGetter

companion var String.companionExtensionVarWithSetter: String = "A"
    set(value) { field = "A:$value" }
fun readCompanionExtensionVarWithSetterInA(): String = String.companionExtensionVarWithSetter

context(c: Int)
companion val String.companionExtensionValWithContext: String get() = "A:$c"
context(_: Int)
fun readCompanionExtensionValWithContextInA(): String = String.companionExtensionValWithContext

// Note: Constants are inlined by the frontend. So, this is not about linkage: `main` gets the value from the library that
// comes first in its list of dependencies, which is consistent with the properties that are resolved during linkage.
// But a constant that is read inside a library always has the value from that library. So, there are no `read*` functions for it.
const val constVal: String = "A"

// MODULE: B
// FILE: lib.kt
package lib

val valWithInitializer: String = "B"
fun readValWithInitializerInB(): String = valWithInitializer

val valWithGetter: String get() = "B"
fun readValWithGetterInB(): String = valWithGetter

var varWithSetter: String = "B"
    set(value) { field = "B:$value" }
fun readVarWithSetterInB(): String = varWithSetter

val String.extensionVal: String get() = "B:$this"
fun readExtensionValInB(receiver: String): String = receiver.extensionVal

context(c: Int)
val valWithContext: String get() = "B:$c"
context(_: Int)
fun readValWithContextInB(): String = valWithContext

context(c: Int)
val String.extensionValWithContext: String get() = "B:$c:$this"
context(_: Int)
fun readExtensionValWithContextInB(receiver: String): String = receiver.extensionValWithContext

companion val String.companionExtensionValWithInitializer: String = "B"
fun readCompanionExtensionValWithInitializerInB(): String = String.companionExtensionValWithInitializer

companion val String.companionExtensionValWithGetter: String get() = "B"
fun readCompanionExtensionValWithGetterInB(): String = String.companionExtensionValWithGetter

companion var String.companionExtensionVarWithSetter: String = "B"
    set(value) { field = "B:$value" }
fun readCompanionExtensionVarWithSetterInB(): String = String.companionExtensionVarWithSetter

context(c: Int)
companion val String.companionExtensionValWithContext: String get() = "B:$c"
context(_: Int)
fun readCompanionExtensionValWithContextInB(): String = String.companionExtensionValWithContext

const val constVal: String = "B"

// MODULE: main(B, A)
// FILE: main.kt
import lib.*

fun check(property: String, expected: String, readInA: String, readInB: String, readInMain: String): String? = when {
    readInA != expected -> "Fail $property read in A: $readInA"
    readInB != expected -> "Fail $property read in B: $readInB"
    readInMain != expected -> "Fail $property read in main: $readInMain"
    else -> null
}

fun box(): String {
    val expected = "B"

    return check(
        property = "valWithInitializer",
        expected,
        readInA = readValWithInitializerInA(),
        readInB = readValWithInitializerInB(),
        readInMain = valWithInitializer
    ) ?: check(
        property = "valWithGetter",
        expected,
        readInA = readValWithGetterInA(),
        readInB = readValWithGetterInB(),
        readInMain = valWithGetter
    ) ?: check(
        property = "varWithSetter (initial)",
        expected,
        readInA = readVarWithSetterInA(),
        readInB = readVarWithSetterInB(),
        readInMain = varWithSetter
    ) ?: run {
        varWithSetter = "x"
        check(
            property = "varWithSetter (after set)",
            "$expected:x",
            readInA = readVarWithSetterInA(),
            readInB = readVarWithSetterInB(),
            readInMain = varWithSetter
        )
    } ?: check(
        property = "extensionVal",
        "$expected:y",
        readInA = readExtensionValInA("y"),
        readInB = readExtensionValInB("y"),
        readInMain = "y".extensionVal
    ) ?: with(42) {
        check(
            property = "valWithContext",
            "$expected:42",
            readInA = readValWithContextInA(),
            readInB = readValWithContextInB(),
            readInMain = valWithContext
        )
    } ?: with(42) {
        check(
            property = "extensionValWithContext",
            "$expected:42:y",
            readInA = readExtensionValWithContextInA("y"),
            readInB = readExtensionValWithContextInB("y"),
            readInMain = "y".extensionValWithContext
        )
    } ?: check(
        property = "companionExtensionValWithInitializer",
        expected,
        readInA = readCompanionExtensionValWithInitializerInA(),
        readInB = readCompanionExtensionValWithInitializerInB(),
        readInMain = String.companionExtensionValWithInitializer
    ) ?: check(
        property = "companionExtensionValWithGetter",
        expected,
        readInA = readCompanionExtensionValWithGetterInA(),
        readInB = readCompanionExtensionValWithGetterInB(),
        readInMain = String.companionExtensionValWithGetter
    ) ?: check(
        property = "companionExtensionVarWithSetter (initial)",
        expected,
        readInA = readCompanionExtensionVarWithSetterInA(),
        readInB = readCompanionExtensionVarWithSetterInB(),
        readInMain = String.companionExtensionVarWithSetter
    ) ?: run {
        String.companionExtensionVarWithSetter = "x"
        check(
            property = "companionExtensionVarWithSetter (after set)",
            "$expected:x",
            readInA = readCompanionExtensionVarWithSetterInA(),
            readInB = readCompanionExtensionVarWithSetterInB(),
            readInMain = String.companionExtensionVarWithSetter
        )
    } ?: with(42) {
        check(
            property = "companionExtensionValWithContext",
            "$expected:42",
            readInA = readCompanionExtensionValWithContextInA(),
            readInB = readCompanionExtensionValWithContextInB(),
            readInMain = String.companionExtensionValWithContext
        )
    } ?: if (constVal != expected) "Fail constVal: $constVal" else "OK"
}
