/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.lightTree

import org.jetbrains.kotlin.KtInMemoryTextSourceFile
import org.jetbrains.kotlin.ObsoleteTestInfrastructure
import org.jetbrains.kotlin.fir.builder.AbstractRawFirBuilderTestCase
import org.jetbrains.kotlin.fir.builder.StubFirScopeProvider
import org.jetbrains.kotlin.fir.resolve.providers.impl.FirProviderImpl
import org.jetbrains.kotlin.fir.scopes.FirKotlinScopeProvider
import org.jetbrains.kotlin.fir.session.FirSessionFactoryHelper
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.toSourceLinesMapping
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class FirProviderCallableNamesTest : AbstractRawFirBuilderTestCase() {
    @Test
    fun callableNamesFollowFileRegistrationAndIndexRebuild() {
        @OptIn(ObsoleteTestInfrastructure::class)
        val session = FirSessionFactoryHelper.createEmptySession()
        val converter = LightTree2Fir(session, StubFirScopeProvider, diagnosticsReporter = null)
        val provider = FirProviderImpl(session, FirKotlinScopeProvider())
        val names = provider.symbolProvider.symbolNamesProvider

        fun file(name: String, text: String) = converter.buildFirFile(
            text, KtInMemoryTextSourceFile(name, name, text), text.toSourceLinesMapping()
        )

        val first = file("First.kt", "package p; val a = 1; fun b() {}; fun b(x: Int) {}")
        val second = file("Second.kt", "package p; fun c() {}; val b = 2")
        val other = file("Other.kt", "package q; fun d() {}")
        val packageName = FqName("p")

        provider.recordFile(first)
        provider.recordFile(other)
        val original = names.getTopLevelCallableNamesInPackage(packageName).orEmpty()
        assertEquals(listOf("b", "a"), original.map(Name::asString))

        provider.recordFile(second)
        assertEquals(listOf("b", "c", "a"), names.getTopLevelCallableNamesInPackage(packageName)?.map(Name::asString))
        assertEquals(listOf("b", "a"), original.map(Name::asString))

        provider.ensureConsistent(listOf(other))
        assertEquals(emptySet<Name>(), names.getTopLevelCallableNamesInPackage(packageName))
        assertEquals(setOf(Name.identifier("d")), names.getTopLevelCallableNamesInPackage(FqName("q")))
    }
}
