// WITH_STDLIB
@file:OptIn(kotlinx.parcelize.Experimental::class)
@file:JvmName("TestKt")
package test

import android.os.Parcelable
import java.io.Serializable
import kotlinx.parcelize.DataClass
import kotlinx.parcelize.Parcelize
import kotlinx.parcelize.parcelableCreator

@Parcelize
data class Item(val name: String) : Parcelable

data class SerialItem(val value: Int) : Serializable

data class Box<T : Parcelable?>(val x: T & Any)

@Parcelize
data class P<T : Parcelable?>(val x: T & Any) : Parcelable

@Parcelize
data class AllSupported<
    TParcelable : Parcelable?,
    TCharSequence : CharSequence?,
    TSerializable : Serializable?,
    TIndirect : TParcelable & Any,
>(
    val parcelable: TParcelable & Any,
    val charSequence: TCharSequence & Any,
    val serializable: TSerializable & Any,
    val indirect: TIndirect,
    val list: List<TParcelable & Any>,
    val map: Map<String, TParcelable & Any>,
    val dataClass: @DataClass Box<TParcelable>,
) : Parcelable

fun box() = parcelTest { parcel ->
    val p = P<Item?>(Item("hello"))
    p.writeToParcel(parcel, 0)

    val all = AllSupported<Item?, CharSequence?, SerialItem?, Item>(
        parcelable = Item("p"),
        charSequence = "cs",
        serializable = SerialItem(42),
        indirect = Item("ind"),
        list = listOf(Item("l1"), Item("l2")),
        map = mapOf("k" to Item("v")),
        dataClass = Box(Item("dc")),
    )
    all.writeToParcel(parcel, 0)

    val bytes = parcel.marshall()
    parcel.unmarshall(bytes, 0, bytes.size)
    parcel.setDataPosition(0)

    val p2 = parcelableCreator<P<*>>().createFromParcel(parcel)
    assert(p2 == p)

    val all2 = parcelableCreator<AllSupported<*, *, *, *>>().createFromParcel(parcel)
    assert(all2 == all)
}
