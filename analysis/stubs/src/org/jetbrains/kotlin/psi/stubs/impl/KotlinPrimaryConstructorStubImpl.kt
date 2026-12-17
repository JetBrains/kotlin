/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.psi.stubs.impl

import com.intellij.psi.stubs.StubElement
import com.intellij.util.io.StringRef
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.metadata.deserialization.VersionRequirement
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.psi.KtImplementationDetail
import org.jetbrains.kotlin.psi.KtPrimaryConstructor
import org.jetbrains.kotlin.psi.stubs.KotlinConstructorStub
import org.jetbrains.kotlin.psi.stubs.KotlinStubElement
import org.jetbrains.kotlin.psi.stubs.StubUtils

@KtImplementationDetail
class KotlinPrimaryConstructorStubImpl(
    parent: StubElement<*>?,
    private val containingClassName: StringRef?,
    override val kdocText: String?,
    /**
     * The version requirements from the metadata of the declaration, or `null` if it has none.
     * Only stubs built from compiled metadata have this information; it is always `null` for stubs built from sources.
     */
    val versionRequirements: List<VersionRequirement>?,
) : KotlinStubBaseImpl<KtPrimaryConstructor>(parent, KtNodeTypes.PRIMARY_CONSTRUCTOR),
    KotlinConstructorStub<KtPrimaryConstructor> {
    override val fqName: FqName? get() = null
    override fun getName(): String? = StringRef.toString(containingClassName)
    override val isTopLevel: Boolean get() = false
    override val isExtension: Boolean get() = false
    override val mayHaveContract: Boolean get() = false
    override val hasNoExpressionBody: Boolean get() = true
    override val hasBody: Boolean get() = false
    override val isDelegatedCallToThis: Boolean get() = false
    override val isExplicitDelegationCall: Boolean get() = false

    @KtImplementationDetail
    override fun copyInto(newParent: StubElement<*>?): KotlinPrimaryConstructorStubImpl = KotlinPrimaryConstructorStubImpl(
        parent = newParent,
        containingClassName = containingClassName,
        kdocText = kdocText,
        versionRequirements = versionRequirements,
    )

    @KtImplementationDetail
    override fun isEquivalentTo(other: KotlinStubElement<*>): Boolean =
        other is KotlinPrimaryConstructorStubImpl &&
                other.containingClassName == containingClassName &&
                other.kdocText == kdocText &&
                StubUtils.areVersionRequirementsEquivalent(other.versionRequirements, versionRequirements)
}
