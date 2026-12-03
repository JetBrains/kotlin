/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.target.generator

import org.jetbrains.kotlin.generators.util.GeneratorsFileUtil
import java.nio.file.Path
import kotlin.io.path.*

private const val USAGE = """Usage: <mode> <kotlin-native-targets.yaml> <output>
  konan-targets     <output> is the generation root of :native:kotlin-konan-targets
  native-hosts      <output> is the generation root of :native:kotlin-native-utils"""

fun main(args: Array<String>) {
    require(args.size == 3) { USAGE }
    val [mode, targetsFile, output] = args
    val nativeTargets = NativeTargetsParser.parse(Path(targetsFile))

    when (mode) {
        "konan-targets" -> writeGenerationRoot(Path(output), generateKonanTargets(nativeTargets))
        "native-hosts" -> writeGenerationRoot(Path(output), generateNativeHostsData(nativeTargets))
        else -> error("Unknown mode '$mode'.\n$USAGE")
    }
}

/** Writes [files] into [root] and deletes the files of the root that are no longer generated. */
private fun writeGenerationRoot(root: Path, vararg files: GeneratedFile) {
    val written = files.map { file ->
        root.resolve(file.relativePath).also {
            GeneratorsFileUtil.writeFileIfContentChanged(it.toFile(), file.content, logNotChanged = false)
        }
    }.toSet()

    if (root.exists()) {
        root.walk().filter { it.isRegularFile() && it !in written }.forEach {
            // Writing empty content first reports a "Re-generation needed!" problem on TeamCity, as for a changed file.
            GeneratorsFileUtil.writeFileIfContentChanged(it.toFile(), "", logNotChanged = false)
            it.deleteExisting()
        }
    }
}
