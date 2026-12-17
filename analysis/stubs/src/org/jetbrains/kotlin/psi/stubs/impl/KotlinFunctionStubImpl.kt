/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.psi.stubs.impl

import com.intellij.psi.stubs.StubElement
import com.intellij.util.io.StringRef
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.contracts.description.KtContractDescriptionElement
import org.jetbrains.kotlin.metadata.deserialization.VersionRequirement
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.psi.KtImplementationDetail
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.stubs.KotlinFunctionStub
import org.jetbrains.kotlin.psi.stubs.KotlinStubElement
import org.jetbrains.kotlin.psi.stubs.StubUtils

@KtImplementationDetail
class KotlinFunctionStubImpl(
    parent: StubElement<*>?,
    private val nameRef: StringRef?,
    override val isTopLevel: Boolean,
    override val fqName: FqName?,
    override val isExtension: Boolean,
    override val hasNoExpressionBody: Boolean,
    override val hasBody: Boolean,
    override val hasTypeParameterListBeforeFunctionName: Boolean,
    override val mayHaveContract: Boolean,
    override val kdocText: String?,
    /**
     * The version requirements from the metadata of the declaration, or `null` if it has none.
     * Only stubs built from compiled metadata have this information; it is always `null` for stubs built from sources.
     */
    val versionRequirements: List<VersionRequirement>?,
    val contract: List<KtContractDescriptionElement<KotlinTypeBean, Nothing?>>?,
    val origin: KotlinStubOrigin?,
) : KotlinStubBaseImpl<KtNamedFunction>(parent, KtNodeTypes.FUN), KotlinFunctionStub {
    init {
        if (isTopLevel && fqName == null) {
            throw IllegalArgumentException("fqName shouldn't be null for top level functions")
        }
    }

    override fun getName(): String? = StringRef.toString(nameRef)

    @KtImplementationDetail
    override fun copyInto(newParent: StubElement<*>?): KotlinFunctionStubImpl = KotlinFunctionStubImpl(
        parent = newParent,
        nameRef = nameRef,
        isTopLevel = isTopLevel,
        fqName = fqName,
        isExtension = isExtension,
        hasNoExpressionBody = hasNoExpressionBody,
        hasBody = hasBody,
        hasTypeParameterListBeforeFunctionName = hasTypeParameterListBeforeFunctionName,
        mayHaveContract = mayHaveContract,
        kdocText = kdocText,
        versionRequirements = versionRequirements,
        contract = contract,
        origin = origin,
    )

    @KtImplementationDetail
    override fun isEquivalentTo(other: KotlinStubElement<*>): Boolean =
        other is KotlinFunctionStubImpl &&
                other.nameRef == nameRef &&
                other.fqName == fqName &&
                other.isTopLevel == isTopLevel &&
                other.isExtension == isExtension &&
                other.hasBody == hasBody &&
                other.hasNoExpressionBody == hasNoExpressionBody &&
                other.mayHaveContract == mayHaveContract &&
                other.hasTypeParameterListBeforeFunctionName == hasTypeParameterListBeforeFunctionName &&
                other.origin == origin &&
                other.kdocText == kdocText &&
                StubUtils.areVersionRequirementsEquivalent(other.versionRequirements, versionRequirements) &&
                other.contract == contract
}
