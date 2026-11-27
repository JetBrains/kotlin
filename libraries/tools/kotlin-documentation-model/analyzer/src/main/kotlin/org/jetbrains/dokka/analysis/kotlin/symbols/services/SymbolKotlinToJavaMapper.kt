/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.dokka.analysis.kotlin.symbols.services

import org.jetbrains.dokka.analysis.kotlin.internal.KotlinToJavaService
import org.jetbrains.kotlin.documentation.analyzer.ids.escape
import org.jetbrains.kotlin.documentation.analyzer.ids.unescapeName
import org.jetbrains.kotlin.builtins.jvm.JavaToKotlinClassMap // see https://github.com/Kotlin/dokka/issues/3226
import org.jetbrains.kotlin.documentation.KdElementId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName

/**
 * This is copy-pasted from org.jetbrains.dokka.analysis.kotlin.descriptors.compiler.impl.DescriptorKotlinToJavaMapper
 */
internal class SymbolKotlinToJavaMapper : KotlinToJavaService {

    override fun findAsJava(kotlinDeclarationId: KdElementId): KdElementId? {
        val classId = classIdFromDeclarationId(kotlinDeclarationId)
        return JavaToKotlinClassMap.mapKotlinToJava(classId.asSingleFqName().toUnsafe())?.let { KdElementId(it.escape()) }
    }

    /**
     * Reconstructs the [ClassId] encoded in a classifier declaration ID; the inverse of the ID generation for
     * classifiers. Only valid for classifier IDs.
     */
    private fun classIdFromDeclarationId(declarationId: KdElementId): ClassId {
        val relativeId = declarationId.value.substringAfter('/', "")
        require(relativeId.isNotEmpty()) { "Not a classifier declaration ID: $declarationId" }
        val packageName = declarationId.value.substringBefore('/').split('.').joinToString(".") { unescapeName(it) }
        val classNames = relativeId.split('.').joinToString(".") { unescapeName(it) }
        return ClassId(FqName(packageName), FqName(classNames), false)
    }
}
