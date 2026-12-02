/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.analysis.diagnostics

import org.jetbrains.kotlin.diagnostics.getTightOffsetsFor
import org.jetbrains.kotlin.fir.session.sourcesToPathsMapper
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.toLinesMapping

data class PhysicalLocation(
    val filePath: String,
    val line: Int,
    val column: Int,
    val endLine: Int,
)

fun FirBasedSymbol<*>.toPhysicalLocation(): PhysicalLocation? {
    val source = source
    val filePath = source?.let(moduleData.session.sourcesToPathsMapper::getSourceFilePath) ?: return null
    val linesMapping = source.toLinesMapping()
    // We don't render surrounding fillers in `FirDiagnosticRenderers.SYMBOL` et al.
    val [startOffset, endOffset] = getTightOffsetsFor(source)
    val [line, column] = linesMapping.getLineAndColumnByOffset(startOffset)
        .let { [line, column] -> (line + 1) to (column + 1) }
    val endLine = linesMapping.getLineAndColumnByOffset(endOffset).first + 1
    return PhysicalLocation(filePath, line, column, endLine)
}
