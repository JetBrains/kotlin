/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test

import com.intellij.openapi.Disposable
import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.disposeRootInWriteAction
import org.jetbrains.kotlin.cli.common.messages.GroupingMessageCollector
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.pipeline.ArgumentsPipelineArtifact
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmConfigurationPipelinePhase
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmFrontendPipelinePhase
import org.jetbrains.kotlin.config.Services
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.StandardTypes
import org.jetbrains.kotlin.fir.resolve.subtract
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.fir.withSession
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.platform.jvm.JvmPlatforms
import org.jetbrains.kotlin.test.util.KtTestUtil
import org.jetbrains.kotlin.types.TypeApproximatorConfiguration
import org.jetbrains.kotlin.util.PerformanceManagerImpl
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class ConeTypeUnitTests {
    @Test
    @OptIn(DelicateIntersectionConstructor::class)
    fun `approximation of intersection type with upper bound`() {
        runWithSession { session ->
            val intersectionType = ConeIntersectionType(
                listOf(
                    ConeIntegerLiteralConstantTypeImpl.create(1, false, { true }),
                    ConeClassLikeTypeImpl(StandardClassIds.CharSequence.toLookupTag(), arrayOf(), false)
                ),
                ConeClassLikeTypeImpl(StandardClassIds.Number.toLookupTag(), emptyArray(), false)
            )

            val approximatedType = session.typeApproximator.approximateToSuperType(
                intersectionType,
                TypeApproximatorConfiguration.IntermediateApproximationToSupertypeAfterCompletionInK2
            ) as ConeIntersectionType

            assertTrue(approximatedType.intersectedTypes.none { it is ConeIntegerLiteralConstantType })
            assertNotNull(approximatedType.upperBoundForApproximation)
        }
    }

    @OptIn(DelicateUnionConstructor::class)
    @Test
    fun nonErrorComponents() {
        runWithSession { session ->
            assertEquals(
                StandardClassIds.Nothing.constructClassLikeType(),
                ConeUnionType(
                    [
                        StandardClassIds.Nothing.constructClassLikeType(),
                        StandardClassIds.RichError.constructClassLikeType()
                    ],
                    Empty
                ).nonErrorComponent(session)
            )
            assertEquals(
                StandardClassIds.Nothing.constructClassLikeType(isMarkedNullable = true),
                ConeUnionType(
                    [
                        StandardClassIds.Nothing.constructClassLikeType(isMarkedNullable = true),
                        StandardClassIds.RichError.constructClassLikeType()
                    ],
                    Empty
                ).nonErrorComponent(session)
            )
            assertEquals(
                StandardClassIds.Nothing.constructClassLikeType(),
                ConeUnionType(
                    [
                        StandardClassIds.RichError.constructClassLikeType(),
                        StandardClassIds.Nothing.constructClassLikeType(),
                    ],
                    Empty
                ).nonErrorComponent(session)
            )
            assertEquals(
                StandardClassIds.Nothing.constructClassLikeType(isMarkedNullable = true),
                ConeUnionType(
                    [
                        StandardClassIds.RichError.constructClassLikeType(isMarkedNullable = true),
                        StandardClassIds.Nothing.constructClassLikeType(),
                    ],
                    Empty
                ).nonErrorComponent(session)
            )
        }
    }

    @OptIn(DelicateUnionConstructor::class)
    @Test
    fun `nonErrorComponent drops abbreviation of first error component`() {
        runWithSession { session ->
            // typealias MaybeNotFound = RichError?
            // MaybeNotFound | E1
            val alias = ClassId.topLevel(FqName("MaybeNotFound")).constructClassLikeType(isMarkedNullable = true)
            val first = StandardClassIds.RichError.constructClassLikeType(isMarkedNullable = true)
                .withAttributes(ConeAttributes.create([AbbreviatedTypeAttribute(alias)]))
            val e1 = ClassId.topLevel(FqName("E1")).constructClassLikeType()
            val nonErrorComponent = ConeUnionType([first, e1], Empty).nonErrorComponent(session)

            assertEquals(StandardClassIds.Nothing.constructClassLikeType(isMarkedNullable = true), nonErrorComponent)
            assertNull(nonErrorComponent.abbreviatedType)
        }
    }

    @OptIn(DelicateUnionConstructor::class)
    @Test
    fun `withNullability updates attributes of union type`() {
        runWithSession { session ->
            // typealias A = String | E1
            val alias = ClassId.topLevel(FqName("A")).constructClassLikeType()
            val attributes = ConeAttributes.create([CompilerConeAttributes.EnhancedNullability, AbbreviatedTypeAttribute(alias)])
            val e1 = ClassId.topLevel(FqName("E1")).constructClassLikeType()
            val union = ConeUnionType([StandardClassIds.String.constructClassLikeType(), e1], attributes)

            val nullableUnion = union.withNullability(true, session.typeContext)

            assertFalse(nullableUnion.hasEnhancedNullability)
            assertEquals(alias.withNullability(true, session.typeContext), nullableUnion.abbreviatedType)
        }
    }

    @OptIn(DelicateUnionConstructor::class)
    @Test
    fun `subtract error component from union with flexible Nothing`() {
        runWithSession { session ->
            val e1 = ClassId.topLevel(FqName("E1")).constructClassLikeType()
            val e2 = ClassId.topLevel(FqName("E2")).constructClassLikeType()
            val flexibleNothing = StandardTypes.Nothing.toTrivialFlexibleType(session.typeContext)
            val union = ConeUnionType([flexibleNothing, e1, e2], Empty)
            withSession(session) {
                assertEquals(
                    ConeUnionType([flexibleNothing, e1], Empty),
                    union.subtract([e2])
                )
            }
        }
    }

    @OptIn(DelicateUnionConstructor::class)
    @Test
    fun `unionize preserves attributes`() {
        runWithSession { session ->
            val union = ConeUnionType(
                [
                    StandardClassIds.Nothing.constructClassLikeType(attributes = ConeAttributes.create([CompilerConeAttributes.EnhancedNullability])),
                    StandardClassIds.RichError.constructClassLikeType()
                ],
                Empty
            )

            val unionized = ConeTypeUnionizer.unionize(
                [union, StandardClassIds.RichError.constructClassLikeType()],
                Empty,
                session.typeContext
            ) as ConeUnionType

            assertTrue(CompilerConeAttributes.EnhancedNullability in unionized.components.first().attributes)
        }
    }

    @OptIn(DelicateUnionConstructor::class)
    @Test
    fun `unionize preserves attributes2`() {
        runWithSession { session ->
            val union = ConeUnionType(
                [
                    StandardClassIds.Nothing.constructClassLikeType(),
                    StandardClassIds.RichError.constructClassLikeType()
                ],
                ConeAttributes.create([CompilerConeAttributes.EnhancedNullability])
            )

            val unionized = ConeTypeUnionizer.unionize(
                [union, StandardClassIds.RichError.constructClassLikeType()],
                Empty,
                session.typeContext
            ) as ConeUnionType

            assertTrue(CompilerConeAttributes.EnhancedNullability in unionized.components.first().attributes)
        }
    }

    private fun runWithSession(f: (FirSession) -> Unit) {
        val disposable = Disposer.newDisposable("FirApproximationTest")
        try {
            val session = createSession(disposable)
            f(session)
        } finally {
            disposeRootInWriteAction(disposable)
        }
    }

    private fun createSession(
        rootDisposable: Disposable,
    ): FirSession {
        val emptyInput = ArgumentsPipelineArtifact(
            arguments = K2JVMCompilerArguments().apply {
                noStdlib = true
                noReflect = true
                noJdk = true
                allowNoSourceFiles = true
                classpath = KtTestUtil.findMockJdkRtJar().absolutePath
            },
            services = Services.EMPTY,
            rootDisposable,
            GroupingMessageCollector(MessageCollector.NONE, false, false),
            PerformanceManagerImpl(JvmPlatforms.defaultJvmPlatform, "stub for approximation test"),
        )
        val configurationOutput = JvmConfigurationPipelinePhase.executePhase(emptyInput)
        val frontendOutput = JvmFrontendPipelinePhase.executePhase(configurationOutput)!!
        return frontendOutput.frontendOutput.outputs.first().session
    }
}
