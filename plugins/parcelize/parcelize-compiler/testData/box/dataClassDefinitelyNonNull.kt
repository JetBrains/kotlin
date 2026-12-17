// https://issuetracker.google.com/591007729
// WITH_STDLIB
@file:OptIn(kotlinx.parcelize.Experimental::class)
@file:JvmName("TestKt")
package test

import android.os.Parcelable
import kotlinx.parcelize.*

data class NonNullBox<T>(val x: T & Any)
data class Inner<U>(val u: U)
data class Outer<T>(val inner: Inner<T & Any>)
data class ListBox<T>(val xs: List<T & Any>)

@Parcelize
data class Test(
    val nested: @DataClass NonNullBox<NonNullBox<Int>>,
    val nullableArgument: @DataClass NonNullBox<String?>,
    val typeArgument: @DataClass Outer<Outer<Int>>,
    val listElement: @DataClass ListBox<ListBox<Int>>,
) : Parcelable

fun box() = parcelTest { parcel ->
    val test = Test(
        NonNullBox(NonNullBox(1)),
        NonNullBox("x"),
        Outer(Inner(Outer(Inner(2)))),
        ListBox(listOf(ListBox(listOf(3, 4)))),
    )
    test.writeToParcel(parcel, 0)

    val bytes = parcel.marshall()
    parcel.unmarshall(bytes, 0, bytes.size)
    parcel.setDataPosition(0)

    val test2 = parcelableCreator<Test>().createFromParcel(parcel)
    check(test == test2) { "Expected $test, got $test2" }
    check(parcel.dataAvail() == 0) { "Parcel has ${parcel.dataAvail()} unread bytes" }
}
