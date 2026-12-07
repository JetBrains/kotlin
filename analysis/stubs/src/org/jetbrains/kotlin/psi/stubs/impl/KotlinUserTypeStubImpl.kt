/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.psi.stubs.impl

import com.intellij.psi.stubs.StubElement
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.constant.ConstantValue
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.KtImplementationDetail
import org.jetbrains.kotlin.psi.KtProjectionKind
import org.jetbrains.kotlin.psi.KtUserType
import org.jetbrains.kotlin.psi.stubs.KotlinStubElement
import org.jetbrains.kotlin.psi.stubs.KotlinUserTypeStub
import org.jetbrains.kotlin.types.model.FlexibleTypeMarker
import org.jetbrains.kotlin.types.model.KotlinTypeMarker
import org.jetbrains.kotlin.types.model.SimpleTypeMarker
import org.jetbrains.kotlin.types.model.TypeArgumentMarker

/**
 * @param upperBound If [upperBound] exists, this [KotlinUserTypeStubImpl] is a *flexible type* with itself as the lower bound and
 *  [upperBound] as the upper bound.
 * @param isRaw Whether this flexible type is a raw Java type. A type without an [upperBound] is never raw.
 * @param abbreviatedType The type alias application from which this type was originally expanded. It can be used to render or navigate to
 *  the original type alias instead of the expanded type.
 */
@KtImplementationDetail
class KotlinUserTypeStubImpl(
    parent: StubElement<*>?,
    val upperBound: KotlinTypeBean?,
    val isRaw: Boolean,
    val abbreviatedType: KotlinClassTypeBean?,
) : KotlinStubBaseImpl<KtUserType>(parent, KtNodeTypes.USER_TYPE), KotlinUserTypeStub {
    @KtImplementationDetail
    override fun copyInto(newParent: StubElement<*>?): KotlinUserTypeStubImpl = KotlinUserTypeStubImpl(
        parent = newParent,
        upperBound = upperBound,
        isRaw = isRaw,
        abbreviatedType = abbreviatedType,
    )

    @KtImplementationDetail
    override fun isEquivalentTo(other: KotlinStubElement<*>): Boolean =
        other is KotlinUserTypeStubImpl &&
                other.abbreviatedType == abbreviatedType &&
                other.upperBound == upperBound &&
                other.isRaw == isRaw
}

@KtImplementationDetail
sealed interface KotlinTypeBean : KotlinTypeMarker {
    val nullable: Boolean
}

/**
 * A [KotlinTypeBean] which is not a [flexible type][KotlinFlexibleTypeBean].
 */
@KtImplementationDetail
sealed interface KotlinRigidTypeBean : KotlinTypeBean {
    /**
     * The type annotations of this type. The abbreviation of a type and the upper bound of a flexible type have none of their own:
     * they get the annotations of the expanded type and of the lower bound, and the abbreviation of a union gets those of its primary type.
     */
    val annotations: List<KotlinAnnotationBean>
}

/**
 * @param isRaw Whether this flexible type is a raw Java type.
 */
@KtImplementationDetail
data class KotlinFlexibleTypeBean(
    val lowerBound: KotlinTypeBean,
    val upperBound: KotlinTypeBean,
    val isRaw: Boolean,
) : KotlinTypeBean, FlexibleTypeMarker {
    override val nullable: Boolean
        get() = lowerBound.nullable
}

/**
 * If this [KotlinClassTypeBean] is an expanded type, [abbreviatedType] stores its abbreviated type (an application of a type alias),
 * similar to [KotlinUserTypeStubImpl.abbreviatedType]. The abbreviated type may itself contain type arguments, which are represented as
 * class type beans of *expanded types*. This allows resolving the expanded type instead of the abbreviated type if any type alias contained
 * in the type is not resolvable from a given use site.
 *
 * For example:
 *
 * ```
 * // Library L1
 * typealias ListAlias<A> = List<A>
 *
 * // Library L2
 * typealias StringAlias = String
 *
 * // Library L3 (depends on L1, L2)
 * val aliasedStringList: ListAlias<StringAlias> = listOf("")
 *
 * // Module M1 (depends ONLY on L1, L3)
 * aliasedStringList
 * ```
 *
 * `StringAlias` is not resolvable in the use-site module M1, so navigation to the type argument of `ListAlias<StringAlias>` should bring us
 * to `String`. But this is only possible if we preserve the type argument's expanded type. If we instead represented `StringAlias` as a
 * [KotlinClassTypeBean] with class ID `StringAlias`, we'd have no chance to resolve the type to anything.
 *
 * Note that in library L3, `ListAlias<StringAlias>` is the abbreviated type of the expanded type `List<String>` which will be written to
 * the library. `List<String>` is decompiled to a [KotlinUserTypeStubImpl] with a [KotlinClassTypeBean] that represents the abbreviated type
 * `ListAlias<StringAlias>`. The internal structure of that [KotlinClassTypeBean] should roughly correspond to the following:
 *
 * ```
 * KotlinClassTypeBean(
 *   classId: "ListAlias",
 *   arguments: listOf(
 *      KotlinClassTypeBean(
 *          classId: "kotlin.String",
 *          abbreviatedType: KotlinClassTypeBean(classId: "StringAlias"),
 *      ),
 *   ),
 * ```
 */
@KtImplementationDetail
data class KotlinClassTypeBean(
    val classId: ClassId,
    val arguments: List<KotlinTypeArgumentBean>,
    override val nullable: Boolean,
    val abbreviatedType: KotlinClassTypeBean?,
    override val annotations: List<KotlinAnnotationBean>,
) : KotlinRigidTypeBean, SimpleTypeMarker

/**
 * A union type of [primaryType] and [errorTypes], where [primaryType] is `Nothing` if the union consists of error types only.
 *
 * @param abbreviatedType The type alias application from which this union was originally expanded, similar to
 *  [KotlinUnionTypeStubImpl.abbreviatedType].
 */
@KtImplementationDetail
data class KotlinUnionTypeBean(
    val primaryType: KotlinRigidTypeBean,
    val errorTypes: List<KotlinTypeBean>,
    val abbreviatedType: KotlinClassTypeBean?,
    override val annotations: List<KotlinAnnotationBean>,
) : KotlinRigidTypeBean, SimpleTypeMarker {
    override val nullable: Boolean
        get() = primaryType.nullable
}

@KtImplementationDetail
data class KotlinTypeArgumentBean(val projectionKind: KtProjectionKind, val type: KotlinTypeBean?) : TypeArgumentMarker

@KtImplementationDetail
data class KotlinTypeParameterTypeBean(
    val typeParameterName: String,
    override val nullable: Boolean,
    val definitelyNotNull: Boolean,
    override val annotations: List<KotlinAnnotationBean>,
) : KotlinRigidTypeBean, SimpleTypeMarker

/**
 * A type annotation of a [KotlinRigidTypeBean], with the constant values of its arguments.
 */
@KtImplementationDetail
data class KotlinAnnotationBean(val classId: ClassId, val arguments: Map<Name, ConstantValue<*>>)
