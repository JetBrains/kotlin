/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.psi.stubs.impl

import com.intellij.psi.stubs.StubElement
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.psi.KtImplementationDetail
import org.jetbrains.kotlin.psi.KtUnionType
import org.jetbrains.kotlin.psi.stubs.KotlinStubElement
import org.jetbrains.kotlin.psi.stubs.KotlinUnionTypeStub

/**
 * @param upperBound If [upperBound] exists, this [KotlinUnionTypeStubImpl] is a *flexible type* with itself as the lower bound and
 *  [upperBound] as the upper bound, like [KotlinUserTypeStubImpl.upperBound].
 * @param abbreviatedType The type alias application from which this type was originally expanded. It can be used to render or navigate to
 *  the original type alias instead of the expanded type.
 */
@KtImplementationDetail
class KotlinUnionTypeStubImpl(
    parent: StubElement<*>?,
    val upperBound: KotlinTypeBean?,
    val abbreviatedType: KotlinClassTypeBean?,
) : KotlinStubBaseImpl<KtUnionType>(parent, KtNodeTypes.UNION_TYPE), KotlinUnionTypeStub {
    @KtImplementationDetail
    override fun copyInto(newParent: StubElement<*>?): KotlinUnionTypeStubImpl = KotlinUnionTypeStubImpl(
        parent = newParent,
        upperBound = upperBound,
        abbreviatedType = abbreviatedType,
    )

    @KtImplementationDetail
    override fun isEquivalentTo(other: KotlinStubElement<*>): Boolean =
        other is KotlinUnionTypeStubImpl &&
                other.abbreviatedType == abbreviatedType &&
                other.upperBound == upperBound
}
