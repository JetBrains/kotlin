/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.js.swc

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.jetbrains.kotlin.js.config.ModuleKind

/**
 * The `.swcrc` that [GenerateSwcConfig] writes. It mirrors [org.jetbrains.kotlin.platform.js.SwcConfig.getConfigWhen],
 * which the compiler tests use, and `SwcConfigJsonTest` keeps the two in step.
 */
// properties are consumed by the generated serializer only
@Suppress("unused")
@Serializable
internal class SwcConfigJson(
    @SerialName("\$schema")
    val schema: String = "https://swc.rs/schema.json",
    val sourceMaps: Boolean,
    val inputSourceMap: Boolean,
    val jsc: Jsc,
    /** Set for ES modules only. */
    val module: Module? = null,
    /**
     * `false` for every other module kind: the Kotlin compiler already emits the final module system, so swc must
     * treat the input as a script and not wrap it into a module once again.
     */
    val isModule: Boolean? = null,
) {
    @Serializable
    class Jsc(
        val parser: Parser = Parser(),
        /**
         * `false` increases the bundle size, but makes interop with `external` code safer (e.g. extending ES6-based
         * `external` classes, where `loose: true` strips the `new` keyword and causes runtime errors).
         */
        val loose: Boolean = false,
        val externalHelpers: Boolean,
        val target: String,
    )

    @Serializable
    class Parser(
        val syntax: String = "ecmascript",
        val dynamicImport: Boolean = true,
        val functionBind: Boolean = true,
        val importMeta: Boolean = true,
    )

    @Serializable
    class Module(
        val resolveFully: Boolean = true,
        val type: String = "nodenext",
        val outFileExtension: String,
    )

    companion object {
        fun of(sourceMapEnabled: Boolean, target: String, includeExternalHelpers: Boolean, moduleKind: ModuleKind) =
            SwcConfigJson(
                sourceMaps = sourceMapEnabled,
                inputSourceMap = sourceMapEnabled,
                jsc = Jsc(externalHelpers = includeExternalHelpers, target = target),
                module = if (moduleKind == ModuleKind.ES) Module(outFileExtension = moduleKind.jsExtension.removePrefix(".")) else null,
                isModule = if (moduleKind == ModuleKind.ES) null else false,
            )
    }
}
