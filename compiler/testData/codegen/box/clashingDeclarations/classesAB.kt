// TARGET_BACKEND: NATIVE
// ^^^ TODO(KT-91417): Support other backends as well.
// NATIVE_STANDALONE
// DISABLE_NATIVE: cacheMode=STATIC_EVERYWHERE
// DISABLE_NATIVE: cacheMode=INCREMENTAL_PER_FILE
// SKIP_IR_DESERIALIZATION_CHECKS
// LANGUAGE: +CompanionBlocks +CompanionExtensions

// ISSUE: KT-91417
// Both `A` and `B` declare the same top-level classes in the same package.
// The declarations from the library that comes first in the list of dependencies of `main` should be used.
// This is true for any place where a class is used: in `main`, in `A` and in `B`.

// MODULE: A
// FILE: lib.kt
package lib

class RegularClass(val constructorProperty: String = "A") {
    val property: String = "A"
    fun function(): String = "A"
}
fun useRegularClassInA(): String = with(RegularClass()) { "$constructorProperty:$property:${function()}" }

class GenericClass<T>(val value: T) {
    fun function(): String = "A:$value"
}
fun useGenericClassInA(): String = GenericClass(1).function()

data class DataClass(val value: String = "A")
fun useDataClassInA(): String = DataClass().toString()

open class OpenClass {
    open fun function(): String = "A"
}
class OpenClassInheritorInA : OpenClass()
fun useOpenClassInA(): String = OpenClassInheritorInA().function()

interface Interface {
    fun function(): String = "A"
}
fun useInterfaceInA(): String = object : Interface {}.function()

object Object {
    fun function(): String = "A"
}
fun useObjectInA(): String = Object.function()

enum class EnumClass {
    ENTRY;

    fun function(): String = "A"
}
fun useEnumClassInA(): String = EnumClass.ENTRY.function()

class ClassWithCompanionObject {
    companion object {
        fun function(): String = "A"
    }
}
fun useClassWithCompanionObjectInA(): String = ClassWithCompanionObject.function()

class ClassWithCompanionBlock {
    companion {
        fun function(): String = "A"
    }
}
fun useClassWithCompanionBlockInA(): String = ClassWithCompanionBlock.function()

class OuterClass {
    class NestedClass {
        fun function(): String = "A"
    }

    inner class InnerClass {
        fun function(): String = "A"
    }
}
fun useNestedClassInA(): String = OuterClass.NestedClass().function()
fun useInnerClassInA(): String = OuterClass().InnerClass().function()

// MODULE: B
// FILE: lib.kt
package lib

class RegularClass(val constructorProperty: String = "B") {
    val property: String = "B"
    fun function(): String = "B"
}
fun useRegularClassInB(): String = with(RegularClass()) { "$constructorProperty:$property:${function()}" }

class GenericClass<T>(val value: T) {
    fun function(): String = "B:$value"
}
fun useGenericClassInB(): String = GenericClass(1).function()

data class DataClass(val value: String = "B")
fun useDataClassInB(): String = DataClass().toString()

open class OpenClass {
    open fun function(): String = "B"
}
class OpenClassInheritorInB : OpenClass()
fun useOpenClassInB(): String = OpenClassInheritorInB().function()

interface Interface {
    fun function(): String = "B"
}
fun useInterfaceInB(): String = object : Interface {}.function()

object Object {
    fun function(): String = "B"
}
fun useObjectInB(): String = Object.function()

enum class EnumClass {
    ENTRY;

    fun function(): String = "B"
}
fun useEnumClassInB(): String = EnumClass.ENTRY.function()

class ClassWithCompanionObject {
    companion object {
        fun function(): String = "B"
    }
}
fun useClassWithCompanionObjectInB(): String = ClassWithCompanionObject.function()

class ClassWithCompanionBlock {
    companion {
        fun function(): String = "B"
    }
}
fun useClassWithCompanionBlockInB(): String = ClassWithCompanionBlock.function()

class OuterClass {
    class NestedClass {
        fun function(): String = "B"
    }

    inner class InnerClass {
        fun function(): String = "B"
    }
}
fun useNestedClassInB(): String = OuterClass.NestedClass().function()
fun useInnerClassInB(): String = OuterClass().InnerClass().function()

// MODULE: main(A, B)
// FILE: main.kt
import lib.*

class OpenClassInheritorInMain : OpenClass()

fun check(declaration: String, expected: String, usedInA: String, usedInB: String, usedInMain: String): String? = when {
    usedInA != expected -> "Fail $declaration used in A: $usedInA"
    usedInB != expected -> "Fail $declaration used in B: $usedInB"
    usedInMain != expected -> "Fail $declaration used in main: $usedInMain"
    else -> null
}

fun box(): String {
    val expected = "A"

    return check(
        declaration = "RegularClass",
        "$expected:$expected:$expected",
        usedInA = useRegularClassInA(),
        usedInB = useRegularClassInB(),
        usedInMain = with(RegularClass()) { "$constructorProperty:$property:${function()}" }
    ) ?: check(
        declaration = "GenericClass",
        "$expected:1",
        usedInA = useGenericClassInA(),
        usedInB = useGenericClassInB(),
        usedInMain = GenericClass(1).function()
    ) ?: check(
        declaration = "DataClass",
        "DataClass(value=$expected)",
        usedInA = useDataClassInA(),
        usedInB = useDataClassInB(),
        usedInMain = DataClass().toString()
    ) ?: check(
        declaration = "OpenClass",
        expected,
        usedInA = useOpenClassInA(),
        usedInB = useOpenClassInB(),
        usedInMain = OpenClassInheritorInMain().function()
    ) ?: check(
        declaration = "Interface",
        expected,
        usedInA = useInterfaceInA(),
        usedInB = useInterfaceInB(),
        usedInMain = object : Interface {}.function()
    ) ?: check(
        declaration = "Object",
        expected,
        usedInA = useObjectInA(),
        usedInB = useObjectInB(),
        usedInMain = Object.function()
    ) ?: check(
        declaration = "EnumClass",
        expected,
        usedInA = useEnumClassInA(),
        usedInB = useEnumClassInB(),
        usedInMain = EnumClass.ENTRY.function()
    ) ?: check(
        declaration = "ClassWithCompanionObject",
        expected,
        usedInA = useClassWithCompanionObjectInA(),
        usedInB = useClassWithCompanionObjectInB(),
        usedInMain = ClassWithCompanionObject.function()
    ) ?: check(
        declaration = "ClassWithCompanionBlock",
        expected,
        usedInA = useClassWithCompanionBlockInA(),
        usedInB = useClassWithCompanionBlockInB(),
        usedInMain = ClassWithCompanionBlock.function()
    ) ?: check(
        declaration = "OuterClass.NestedClass",
        expected,
        usedInA = useNestedClassInA(),
        usedInB = useNestedClassInB(),
        usedInMain = OuterClass.NestedClass().function()
    ) ?: check(
        declaration = "OuterClass.InnerClass",
        expected,
        usedInA = useInnerClassInA(),
        usedInB = useInnerClassInB(),
        usedInMain = OuterClass().InnerClass().function()
    ) ?: "OK"
}
