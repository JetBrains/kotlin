// https://issuetracker.google.com/590764741
// WITH_STDLIB
@file:OptIn(kotlinx.parcelize.Experimental::class)
@file:JvmName("TestKt")
package test

import android.os.Parcelable
import java.util.TreeMap
import kotlinx.parcelize.*

enum class Color { RED, BLUE }

data class Box<T : List<Int>>(val x: T)
data class EnumBox<T : Enum<T>>(val x: T)
data class EnumListBox<T : Enum<T>>(val x: List<T>)

data class Item(val v: Int)
data class DepItem<A : List<Item>, B : A>(val a: A, val b: B)
data class DepNested<A : List<Item>, B : List<A>>(val a: A, val b: B)
data class DepNullable<A : List<Item>?, B : A>(val a: A, val b: B)
data class DepNullableBound<A : List<Item>, B : A?>(val a: A, val b: B)
data class DepForward<B : A, A : List<Item>>(val a: A, val b: B)
data class DepMap<A : Map<String, Int>, B : A>(val a: A, val b: B)
data class DepMutualEnum<A : Enum<B>, B : A>(val a: A, val b: B)

@Parcelize
data class Holder(
    val inProjection: @DataClass Box<in ArrayList<Int>>,
    val starProjection: @DataClass Box<*>,
    val enumStarProjection: @DataClass EnumBox<*>,
    val enumInProjection: @DataClass EnumBox<in Color>,
    val enumListStarProjection: @DataClass EnumListBox<*>,
    val dependent: @DataClass DepItem<*, *>,
    val dependentNested: @DataClass DepNested<*, *>,
    val dependentNullable: @DataClass DepNullable<*, *>,
    val dependentNullableBound: @DataClass DepNullableBound<*, *>,
    val dependentForward: @DataClass DepForward<*, *>,
    val dependentSibling: @DataClass DepMap<TreeMap<String, Int>, *>,
    val dependentInSibling: @DataClass DepMap<in TreeMap<String, Int>, *>,
    val dependentMutualEnum: @DataClass DepMutualEnum<*, *>,
) : Parcelable

fun box() = parcelTest { parcel ->
    val holder = Holder(
        Box<List<Int>>(listOf(1, 2)),
        Box(listOf(3)),
        EnumBox(Color.RED),
        EnumBox(Color.BLUE),
        EnumListBox(listOf(Color.RED, Color.BLUE)),
        DepItem(listOf(Item(1)), listOf(Item(2))),
        DepNested(listOf(Item(3)), listOf(listOf(Item(4)))),
        DepNullable<List<Item>?, List<Item>?>(listOf(Item(5)), null),
        DepNullableBound<List<Item>, List<Item>?>(listOf(Item(8)), null),
        DepForward(listOf(Item(6)), listOf(Item(7))),
        DepMap(TreeMap(mapOf("a" to 1)), TreeMap(mapOf("b" to 2))),
        DepMap<Map<String, Int>, Map<String, Int>>(mapOf("c" to 3), mapOf("d" to 4)),
        DepMutualEnum(Color.RED, Color.BLUE),
    )
    holder.writeToParcel(parcel, 0)

    val bytes = parcel.marshall()
    parcel.unmarshall(bytes, 0, bytes.size)
    parcel.setDataPosition(0)

    val holder2 = parcelableCreator<Holder>().createFromParcel(parcel)
    check(holder == holder2) { "Expected $holder, got $holder2" }
    check(parcel.dataAvail() == 0) { "Parcel has ${parcel.dataAvail()} unread bytes" }

    // `holder == holder2` also holds if `b` was deserialized as another `Map`, so read it with its static type.
    val sibling: TreeMap<String, Int> = holder2.dependentSibling.b
    check(sibling == mapOf("b" to 2)) { "Expected {b=2}, got $sibling" }
}
