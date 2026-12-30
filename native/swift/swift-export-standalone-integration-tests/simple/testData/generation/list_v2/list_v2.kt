// KIND: STANDALONE
// MODULE: ListExport
// EXPORT_TO_SWIFT
// SWIFT_EXPORT_CONFIG: collectionsV2=true
// FILE: main.kt

fun testListInt(l: List<Int>) = l
fun testListShort(l: List<Short>) = l
fun testListString(l: List<String>) = l
fun testListAny(l: List<Any>) = l

fun testListOptInt(l: List<Int?>) = l
fun testListOptString(l: List<String?>) = l
fun testListOptAny(l: List<Any?>) = l

fun testListListInt(l: List<List<Int>>) = l
fun testListOptListInt(l: List<List<Int>?>) = l
fun testOptListInt(l: List<Int>?) = l

fun testListNothing(l: List<Nothing>) = l
fun testListOptNothing(l: List<Nothing?>) = l

fun testStarList(l: List<*>) = l

fun foo(): MutableList<String> = TODO()

// Typed lists keep their element type, so only the element types are checked against erasure (KT-92013)

class Box<T>(val t: T)

fun takeMutableListOfStrings(l: MutableList<String>): Unit = TODO()

fun takeListOfBoxes(l: List<Box<String>>): Unit = TODO() // unsupported input generic

fun takeListOfUnit(l: List<Unit>): Unit = TODO() // unsupported input generic: Swift sees List_Typed<any _KotlinBridgeable>

fun returnListOfUnit(): List<Unit> = TODO()

// MODULE: ListExport_2
// EXPORT_TO_SWIFT
// SWIFT_EXPORT_CONFIG: collectionsV2=true
// FILE: main_2.kt

package list2

interface MyList<out T>: List<T> {

}

//typealias MyList<T> = List<T>

fun testListInt(l: MyList<Int>) = l
fun testListShort(l: MyList<Short>) = l
fun testListString(l: MyList<String>) = l
fun testListAny(l: MyList<Any>) = l

fun testListOptInt(l: MyList<Int?>) = l
fun testListOptString(l: MyList<String?>) = l
fun testListOptAny(l: MyList<Any?>) = l

fun testListListInt(l: MyList<MyList<Int>>) = l
fun testListOptListInt(l: MyList<MyList<Int>?>) = l
fun testOptListInt(l: MyList<Int>?) = l

fun testListNothing(l: MyList<Nothing>) = l
fun testListOptNothing(l: MyList<Nothing?>) = l

fun testStarList(l: MyList<*>) = l

// MODULE: KT_85380
// EXPORT_TO_SWIFT
// SWIFT_EXPORT_CONFIG: collectionsV2=true
// FILE: main_2.kt

import kotlin.reflect.KClass

fun badKClassList(): List<KClass<*>> = TODO()

@OptIn(kotlin.experimental.ExperimentalObjCRefinement::class)
@HiddenFromObjC
class Hidden

fun badHiddenList(): List<Hidden> = TODO()

fun takeBadHiddenList(l: List<Hidden>): Unit = TODO() // unsupported type: `l: any List` would accept any list

// MODULE: CollectionsV2
// EXPORT_TO_SWIFT
// SWIFT_EXPORT_CONFIG: collectionsV2=true
// FILE: main.kt

open class MyListImpl<T>(impl: List<T>) : List<T> by impl

fun testMyListImplInt(l: MyListImpl<Int>) = l

class MyMutableListImpl<T>(impl: MutableList<T>) : MyListImpl<T>(impl), MutableList<T> by impl

fun testMyMutableListImplInt(l: MyMutableListImpl<Int>) = l

// A generic list keeps only its element type in Swift, so its other type arguments are erased

class Tagged<E, T>(impl: List<E>, val tag: T) : List<E> by impl

fun takeTagged(l: Tagged<String, Int>): Unit = TODO() // unsupported input generic: Swift erases `T`

fun takeTaggedUpperBound(l: Tagged<String, Any?>): Unit = TODO()

class Wrapper<T>(val t: T)

fun takeMyListImplOfWrappers(l: MyListImpl<Wrapper<String>>): Unit = TODO() // unsupported input generic: Swift erases the Wrapper argument
