// https://issuetracker.google.com/590438252
// https://issuetracker.google.com/591007729
// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB
@file:OptIn(kotlinx.parcelize.Experimental::class)

import android.os.Parcelable
import kotlinx.parcelize.DataClass
import kotlinx.parcelize.Parcelize
import kotlinx.parcelize.RawValue

data class Color(val r: Int)

// Recursive through a `T & Any` property.
data class Node(val holder: BoundedHolder<*>?)
data class BoundedHolder<T : Node?>(val x: T & Any)
data class SelfRec<T : SelfRec<T>?>(val next: T & Any)
data class ChainNode(val chain: Chain<*, *>?)
data class Chain<U : ChainNode?, T : U & Any>(val x: T)
data class InNode(val holder: InBoundedHolder<in Nothing>?)
data class InBoundedHolder<T : InNode?>(val x: T & Any)

// Not recursive.
data class BoundedData<T : Color?>(val x: T & Any)
data class BoundedInt<T : Int?>(val x: T & Any)
data class NonNullBox<T>(val x: T & Any)
data class BoundedNestedBox<T : NonNullBox<Int>?>(val x: T & Any)
data class ChainOk<U : Color?, T : U & Any>(val x: T)

@Parcelize
class P(
    val node: <!PARCELABLE_TYPE_CONTAINS_NOT_SUPPORTED!>@DataClass Node<!>,
    val selfRec: <!PARCELABLE_TYPE_CONTAINS_NOT_SUPPORTED!>@DataClass SelfRec<*><!>,
    val chainNode: <!PARCELABLE_TYPE_CONTAINS_NOT_SUPPORTED!>@DataClass ChainNode<!>,
    val inNode: <!PARCELABLE_TYPE_CONTAINS_NOT_SUPPORTED!>@DataClass InNode<!>,
    val rawNode: @RawValue @DataClass Node,
    val rawSelfRec: @RawValue @DataClass SelfRec<*>,
    val rawChainNode: @RawValue @DataClass ChainNode,
    val rawInNode: @RawValue @DataClass InNode,
    val data: <!PARCELABLE_TYPE_CONTAINS_NOT_SUPPORTED!>@DataClass BoundedData<*><!>,
    val int: <!PARCELABLE_TYPE_CONTAINS_NOT_SUPPORTED!>@DataClass BoundedInt<*><!>,
    val nestedBox: <!PARCELABLE_TYPE_CONTAINS_NOT_SUPPORTED!>@DataClass BoundedNestedBox<*><!>,
    val chainOk: <!PARCELABLE_TYPE_CONTAINS_NOT_SUPPORTED!>@DataClass ChainOk<*, *><!>,
) : Parcelable
