// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB
@file:OptIn(kotlinx.parcelize.Experimental::class)

import android.os.IBinder
import android.os.Parcelable
import java.io.Serializable
import kotlinx.parcelize.DataClass
import kotlinx.parcelize.Parcelize

data class Box<T : Parcelable?>(val x: T & Any)

@Parcelize
class P<T : Parcelable?>(val x: T & Any) : Parcelable

@Parcelize
class Supported<
    TParcelable : Parcelable?,
    TCharSequence : CharSequence?,
    TSerializable : Serializable?,
    TIBinder : IBinder?,
    TFunction : (() -> Unit)?,
    TIndirect : TParcelable & Any,
>(
    val parcelable: TParcelable & Any,
    val charSequence: TCharSequence & Any,
    val serializable: TSerializable & Any,
    val binder: TIBinder & Any,
    val function: TFunction & Any,
    val indirect: TIndirect,
    val list: List<TParcelable & Any>,
    val map: Map<String, TParcelable & Any>,
    val dataClass: @DataClass Box<TParcelable>,
) : Parcelable

@Parcelize
class Unsupported<T : Any?>(
    val unsupported: <!PARCELABLE_TYPE_NOT_SUPPORTED!>T & Any<!>,
    val listOfUnsupported: <!PARCELABLE_TYPE_CONTAINS_NOT_SUPPORTED!>List<T & Any><!>,
) : Parcelable
