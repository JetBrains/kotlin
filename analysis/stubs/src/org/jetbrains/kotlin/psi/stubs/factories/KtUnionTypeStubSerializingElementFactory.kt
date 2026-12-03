/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.psi.stubs.factories

import com.intellij.psi.stubs.StubElement
import com.intellij.psi.stubs.StubInputStream
import com.intellij.psi.stubs.StubOutputStream
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.psi.KtUnionType
import org.jetbrains.kotlin.psi.stubs.KotlinUnionTypeStub
import org.jetbrains.kotlin.psi.stubs.elements.deserializeClassTypeBean
import org.jetbrains.kotlin.psi.stubs.elements.deserializeTypeBean
import org.jetbrains.kotlin.psi.stubs.elements.serializeTypeBean
import org.jetbrains.kotlin.psi.stubs.impl.KotlinUnionTypeStubImpl

internal class KtUnionTypeStubSerializingElementFactory(
    private val psiFactory: (KotlinUnionTypeStub) -> KtUnionType,
) : KtStubSerializingElementFactory<KotlinUnionTypeStubImpl, KtUnionType>(
    type = KtNodeTypes.UNION_TYPE,
) {

    override fun createPsi(stub: KotlinUnionTypeStubImpl): KtUnionType = psiFactory(stub)

    override fun createStub(
        psi: KtUnionType,
        parentStub: StubElement<*>?,
    ): KotlinUnionTypeStubImpl = KotlinUnionTypeStubImpl(parent = parentStub, upperBound = null, abbreviatedType = null)

    override fun serialize(stub: KotlinUnionTypeStubImpl, dataStream: StubOutputStream) {
        serializeTypeBean(dataStream, stub.upperBound)
        serializeTypeBean(dataStream, stub.abbreviatedType)
    }

    override fun deserialize(
        dataStream: StubInputStream,
        parentStub: StubElement<*>?,
    ): KotlinUnionTypeStubImpl = KotlinUnionTypeStubImpl(
        parent = parentStub,
        upperBound = deserializeTypeBean(dataStream),
        abbreviatedType = deserializeClassTypeBean(dataStream),
    )
}
