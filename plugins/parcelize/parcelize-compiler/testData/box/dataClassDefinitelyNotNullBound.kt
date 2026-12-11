// https://issuetracker.google.com/590438252
// https://issuetracker.google.com/591007729
// WITH_STDLIB
@file:OptIn(kotlinx.parcelize.Experimental::class)
@file:JvmName("TestKt")
package test

import android.os.Parcelable
import kotlinx.parcelize.*

@Parcelize
data class Item(val name: String) : Parcelable

data class Color(val r: Int)
data class BoundedData<T : Color?>(val x: T & Any)
data class BoundedString<T : String?>(val x: T & Any)
data class BoundedInt<T : Int?>(val x: T & Any)
data class BoundedParcelable<T : Parcelable?>(val x: T & Any)
data class BoundedList<T : List<Color>?>(val x: T & Any)
data class NonNullBox<T>(val x: T & Any)
data class BoundedNestedBox<T : NonNullBox<Int>?>(val x: T & Any)

@Parcelize
data class Test(
    val data: @DataClass BoundedData<*>,
    val string: @DataClass BoundedString<*>,
    val int: @DataClass BoundedInt<*>,
    val parcelable: @DataClass BoundedParcelable<*>,
    val list: @DataClass BoundedList<*>,
    val nestedBox: @DataClass BoundedNestedBox<*>,
) : Parcelable

fun box() = parcelTest { parcel ->
    val test = Test(
        BoundedData(Color(1)),
        BoundedString("x"),
        BoundedInt(2),
        BoundedParcelable(Item("p")),
        BoundedList(listOf(Color(3), Color(4))),
        BoundedNestedBox(NonNullBox(5)),
    )
    test.writeToParcel(parcel, 0)

    val bytes = parcel.marshall()
    parcel.unmarshall(bytes, 0, bytes.size)
    parcel.setDataPosition(0)

    val test2 = parcelableCreator<Test>().createFromParcel(parcel)
    check(test == test2) { "Expected $test, got $test2" }
    check(parcel.dataAvail() == 0) { "Parcel has ${parcel.dataAvail()} unread bytes" }
}
