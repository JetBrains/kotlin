/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.cexport

import org.jetbrains.kotlin.backend.konan.KonanFqNames
import org.jetbrains.kotlin.descriptors.DeclarationDescriptor
import org.jetbrains.kotlin.ir.declarations.IrAnnotationContainer
import org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.resolve.descriptorUtil.annotationClass

internal fun DeclarationDescriptor.isHiddenFromC(): Boolean =
        annotations.any { it.annotationClass?.annotations?.hasAnnotation(KonanFqNames.hidesFromC) == true }

@OptIn(UnsafeDuringIrConstructionAPI::class)
internal fun IrAnnotationContainer.isHiddenFromC(): Boolean =
        annotations.any { it.classSymbol.owner.hasAnnotation(KonanFqNames.hidesFromC) }
