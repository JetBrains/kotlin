package test

import kotlinx.parcelize.*
import android.os.Parcel
import android.os.Parcelable

@Parcelize
class DataWrapper(val data: @DataClass Data) : Parcelable
