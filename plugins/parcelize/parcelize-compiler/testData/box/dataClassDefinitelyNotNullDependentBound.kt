// https://issuetracker.google.com/590438252
// https://issuetracker.google.com/590764741
// WITH_STDLIB
@file:OptIn(kotlinx.parcelize.Experimental::class)
@file:JvmName("TestKt")
package test

import android.os.Parcelable
import kotlinx.parcelize.*

data class Color(val r: Int)
data class ChainOk<U : Color?, T : U & Any>(val x: T)

@Parcelize
data class Test(val chain: @DataClass ChainOk<*, *>) : Parcelable

fun box() = parcelTest { parcel ->
    val test = Test(ChainOk<Color, Color>(Color(1)))
    test.writeToParcel(parcel, 0)

    val bytes = parcel.marshall()
    parcel.unmarshall(bytes, 0, bytes.size)
    parcel.setDataPosition(0)

    val test2 = parcelableCreator<Test>().createFromParcel(parcel)
    check(test == test2) { "Expected $test, got $test2" }
    check(parcel.dataAvail() == 0) { "Parcel has ${parcel.dataAvail()} unread bytes" }
}
