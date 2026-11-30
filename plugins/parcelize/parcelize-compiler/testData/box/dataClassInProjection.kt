// https://issuetracker.google.com/590764741
// WITH_STDLIB
@file:OptIn(kotlinx.parcelize.Experimental::class)
@file:JvmName("TestKt")
package test

import android.os.Parcelable
import kotlinx.parcelize.*

enum class Color { RED, BLUE }

data class Box<T : List<Int>>(val x: T)
data class EnumBox<T : Enum<T>>(val x: T)
data class EnumListBox<T : Enum<T>>(val x: List<T>)

@Parcelize
data class Holder(
    val inProjection: @DataClass Box<in ArrayList<Int>>,
    val starProjection: @DataClass Box<*>,
    val enumStarProjection: @DataClass EnumBox<*>,
    val enumInProjection: @DataClass EnumBox<in Color>,
    val enumListStarProjection: @DataClass EnumListBox<*>,
) : Parcelable

fun box() = parcelTest { parcel ->
    val holder = Holder(
        Box<List<Int>>(listOf(1, 2)),
        Box(listOf(3)),
        EnumBox(Color.RED),
        EnumBox(Color.BLUE),
        EnumListBox(listOf(Color.RED, Color.BLUE)),
    )
    holder.writeToParcel(parcel, 0)

    val bytes = parcel.marshall()
    parcel.unmarshall(bytes, 0, bytes.size)
    parcel.setDataPosition(0)

    val holder2 = parcelableCreator<Holder>().createFromParcel(parcel)
    check(holder == holder2) { "Expected $holder, got $holder2" }
    check(parcel.dataAvail() == 0) { "Parcel has ${parcel.dataAvail()} unread bytes" }
}
