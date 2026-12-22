/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.util

import org.jetbrains.kotlin.ir.expressions.IrAnnotation
import org.jetbrains.kotlin.ir.symbols.IrClassifierSymbol

class SimpleTypeRemapper(
    private val symbolRemapper: SymbolRemapper
) : BaseIrTypeRemapper() {

    override fun remapClassifier(classifier: IrClassifierSymbol): IrClassifierSymbol? {
        return symbolRemapper.getReferencedClassifier(classifier).takeIf { it != classifier }
    }

    override fun remapAnnotations(annotations: List<IrAnnotation>): List<IrAnnotation>? {
        return null
    }
}
