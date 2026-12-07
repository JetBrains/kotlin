/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
@file:OptIn(KtImplementationDetail::class)

package org.jetbrains.kotlin.analysis.stubs

import com.intellij.psi.PsiElement
import com.intellij.psi.PsiInvalidElementAccessException
import com.intellij.psi.StubBasedPsiElement
import com.intellij.psi.stubs.*
import com.intellij.util.io.AbstractStringEnumerator
import com.intellij.util.io.UnsyncByteArrayOutputStream
import org.jetbrains.kotlin.analysis.test.framework.base.AbstractAnalysisApiBasedTest
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtImplementationDetail
import org.jetbrains.kotlin.psi.KtTypeReference
import org.jetbrains.kotlin.psi.stubs.KotlinStubElement
import org.jetbrains.kotlin.psi.stubs.impl.KotlinFileStubImpl
import org.jetbrains.kotlin.test.directives.model.DirectivesContainer
import org.jetbrains.kotlin.test.services.AssertionsService
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.assertions
import org.jetbrains.kotlin.utils.addToStdlib.shouldNotBeCalled
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Powers stub-related tests with tools to validate stubs.
 *
 * @see AbstractStubsTest
 */
abstract class StubsTestEngine {
    /**
     * Computes the stub tree for the given [KtFile]
     */
    abstract fun compute(file: KtFile): KotlinFileStubImpl

    /**
     * Validates the consistency of the given [KotlinFileStubImpl] for the given [KtFile].
     */
    context(testContext: AbstractAnalysisApiBasedTest)
    open fun validate(testServices: TestServices, file: KtFile, fileStub: KotlinFileStubImpl) {
        checkPsiElementTypeConsistency(testServices.assertions, fileStub)
        validateSerializers(testServices.assertions, fileStub)
    }

    /**
     * Validates the stubs of all files of a test together, after [validate] has validated each of them.
     */
    context(testContext: AbstractAnalysisApiBasedTest)
    open fun validateAll(testServices: TestServices, filesAndStubs: List<Pair<KtFile, KotlinFileStubImpl>>) {}

    /**
     * String representation of the given [KotlinFileStubImpl].
     */
    fun render(stub: KotlinFileStubImpl): String = extractAdditionalStubInfo(stub)

    open val additionalDirectives: List<DirectivesContainer> get() = emptyList()

    private fun checkPsiElementTypeConsistency(assertions: AssertionsService, stubElement: StubElement<*>) {
        val psi = stubElement.psi as? StubBasedPsiElement<*>
        if (psi != null) {
            assertions.assertEquals(
                stubElement.elementType,
                psi.iElementType,
            ) {
                "Expected the PSI of `$stubElement` to have the same element type. Instead got: `${psi.iElementType}`."
            }
        }

        stubElement.childrenStubs.forEach {
            checkPsiElementTypeConsistency(assertions, it)
        }
    }

    /**
     * Validates that the stub tree can be serialized and deserialized correctly.
     *
     * This means that a stub serializer wrote the same number of bytes to the output stream as it read during deserialization,
     * and that each deserialized stub is equivalent to its original.
     */
    private fun validateSerializers(assertions: AssertionsService, fileStub: KotlinFileStubImpl) {
        val deserializedStub = serializeAndDeserializeStub(
            originalStub = fileStub,
            deserializedParentStub = null,
            buffer = UnsyncByteArrayOutputStream(),
            storage = StringEnumerator(),
        )

        assertions.assertEquals(
            expected = render(fileStub),
            actual = render(deserializedStub),
        ) { ROUND_TRIP_RENDER_MISMATCH }
    }
}

internal const val ROUND_TRIP_RENDER_MISMATCH = "The deserialized stub must be the same"

private fun <P : PsiElement, S : StubElement<P>> serializeAndDeserializeStub(
    originalStub: S,
    deserializedParentStub: StubElement<*>?,
    buffer: UnsyncByteArrayOutputStream,
    storage: AbstractStringEnumerator,
): S {
    buffer.reset()

    val elementType = if (originalStub is PsiFileStub<*>) {
        originalStub.fileElementType
    } else {
        originalStub.elementType
    }

    val serializer = StubElementRegistryService.getInstance().getStubSerializer(elementType)

    @Suppress("UNCHECKED_CAST")
    serializer as ObjectStubSerializer<StubElement<*>, StubElement<*>>

    serializer.serialize(originalStub, StubOutputStream(buffer, storage))

    val stubInputStream = StubInputStream(buffer.toInputStream(), storage)
    val deserializedStub = serializer.deserialize(stubInputStream, deserializedParentStub) as StubElement<*>
    assertEquals(-1, stubInputStream.read(), "The deserializer has to read the same amount of bytes as the serializer wrote")
    assertEquals(originalStub::class, deserializedStub::class, "The stub class must be the same")
    assertEquals(originalStub.elementType, deserializedStub.elementType, "The stub type must be the same")
    if (originalStub is KotlinStubElement<*>) {
        assertTrue(
            originalStub.isEquivalentTo(deserializedStub as KotlinStubElement<*>),
            "The deserialized stub must be equivalent: $originalStub",
        )
    }

    for (originalChild in originalStub.childrenStubs) {
        serializeAndDeserializeStub(
            originalStub = originalChild,
            deserializedParentStub = deserializedStub,
            buffer = buffer,
            storage = storage,
        )
    }

    @Suppress("UNCHECKED_CAST")
    return deserializedStub as S
}

/**
 * Renders [typeReference] with [render]. The type reference has to come from a stub tree without a file PSI, so an access to
 * the AST, which the stub-based rendering must avoid, fails instead of loading the tree and is rendered as `<AST access>`.
 */
internal fun renderStubBasedTypeText(typeReference: KtTypeReference, render: KtTypeReference.() -> String): String = try {
    typeReference.render()
} catch (_: PsiInvalidElementAccessException) {
    "<AST access>"
}

private class StringEnumerator : AbstractStringEnumerator {
    private val values = HashMap<String, Int>()
    private val strings = mutableListOf<String>()

    override fun enumerate(value: String?): Int {
        if (value == null) return 0

        return values.getOrPut(value) {
            strings += value
            values.size + 1
        }
    }

    override fun valueOf(idx: Int): String? = if (idx == 0) null else strings[idx - 1]

    override fun markCorrupted(): Unit = shouldNotBeCalled()
    override fun close(): Unit = shouldNotBeCalled()
    override fun isDirty(): Boolean = shouldNotBeCalled()
    override fun force(): Unit = shouldNotBeCalled()
}
