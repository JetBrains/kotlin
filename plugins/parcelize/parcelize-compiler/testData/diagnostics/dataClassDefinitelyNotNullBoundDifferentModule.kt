// https://issuetracker.google.com/590438252
// https://issuetracker.google.com/591007729
// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB

// MODULE: lib
// FILE: lib.kt
package test

data class PrivateField(private val x: String)
data class BoundedPrivate<T : PrivateField?>(val x: T & Any)

// MODULE: main(lib)
// FILE: main.kt
@file:OptIn(kotlinx.parcelize.Experimental::class)

package test

import android.os.Parcelable
import kotlinx.parcelize.DataClass
import kotlinx.parcelize.Parcelize
import kotlinx.parcelize.RawValue

@Parcelize
class P(
    val p: <!PARCELABLE_TYPE_CONTAINS_NOT_SUPPORTED!>@DataClass BoundedPrivate<*><!>,
    val rawP: <!PARCELABLE_TYPE_CONTAINS_NOT_SUPPORTED!>@RawValue @DataClass BoundedPrivate<*><!>,
) : Parcelable
