// RUN_PIPELINE_TILL: FRONTEND
// IGNORE_DIRECT_DIAGNOSTICS_CONSISTENCY: KT-93007
@file:OptIn(kotlinx.parcelize.Experimental::class)
package test

import kotlinx.parcelize.Parcelize
import kotlinx.parcelize.PolymorphicSealed
import kotlinx.parcelize.ParcelTag
import android.os.Parcelable

@Parcelize
@PolymorphicSealed
sealed class InconsistentTags : Parcelable {
    @ParcelTag(1)
    data class A(val a: String) : InconsistentTags()

    class Group {
        data class <!INCONSISTENT_PARCEL_TAG, POLYMORPHIC_SEALED_SUBCLASS_MUST_BE_NESTED!>B<!>(val b: String) : InconsistentTags()
    }
}
