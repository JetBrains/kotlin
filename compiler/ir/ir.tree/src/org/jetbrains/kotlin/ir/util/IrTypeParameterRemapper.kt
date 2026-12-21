/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.util

import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.expressions.IrAnnotation
import org.jetbrains.kotlin.ir.symbols.IrClassifierSymbol
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.types.impl.IrSimpleTypeImpl
import org.jetbrains.kotlin.ir.types.impl.makeTypeProjection

/**
 * After moving an [org.jetbrains.kotlin.ir.IrElement], some type parameter references within it may become out of scope.
 * This remapper restores validity by redirecting those references to new type parameters.
 */
open class IrTypeParameterRemapper(
    private val typeParameterMap: Map<IrTypeParameter, IrTypeParameter>
) : BaseTypeRemapper() {

    override fun remapClassifier(classifier: IrClassifierSymbol): IrClassifierSymbol? {
        return (classifier.owner as? IrTypeParameter)?.let { typeParameterMap[it]?.symbol }
    }

    override fun remapAnnotations(annotations: List<IrAnnotation>): List<IrAnnotation>? {
        if (annotations.isEmpty()) return null
        // TODO: that's modifying original type?
        annotations.forEach { it.remapTypes(this@IrTypeParameterRemapper) }
        return annotations
    }
}
