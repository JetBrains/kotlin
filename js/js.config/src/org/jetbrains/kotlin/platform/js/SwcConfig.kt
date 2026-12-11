/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.platform.js

import org.jetbrains.kotlin.js.config.ModuleKind

object SwcConfig {
    public fun getArgumentsWhen(
        inputDirectoryOrFiles: List<String>,
        configPath: String,
        outputDirectory: String,
        environmentCode: String,
        fileExtension: String
    ): List<String> = buildList {
        add("compile")
        inputDirectoryOrFiles.forEach(::add)
        add("--config-file")
        add(configPath)
        add("--env-name=${environmentCode}")
        add("--out-dir")
        add(outputDirectory)
        add("--out-file-extension=${fileExtension.removePrefix(".")}")
        add("--extensions=${fileExtension.removePrefix(".")}")
        add("--copy-files")
        add("--ignore=*js.map")
    }

    public fun getConfigWhen(
        sourceMapEnabled: Boolean,
        target: String,
        includeExternalHelpers: Boolean,
        moduleKind: ModuleKind
    ): Map<String, Any> = buildMap {
        set("\$schema", "https://swc.rs/schema.json")
        set("sourceMaps", sourceMapEnabled)
        set("inputSourceMap", sourceMapEnabled)
        set("jsc", buildMap {
            set("parser", buildMap {
                set("syntax", "ecmascript")
                set("dynamicImport", true)
                set("functionBind", true)
                set("importMeta", true)
            })
            // `loose: false` increases the bundle size, but makes interop with `external` code safer (e.g. extending
            // ES6-based `external` classes, where `loose: true` strips the `new` keyword and causes runtime errors).
            // TODO: Re-investigate using `loose: true` in the future if SWC allows finer-grained configuration.
            set("loose", false)
            set("externalHelpers", includeExternalHelpers)
            set("target", target)
        })

        if (moduleKind === ModuleKind.ES) {
            set("module", buildMap {
                set("resolveFully", true)
                set("type", "nodenext")
                set("outFileExtension", moduleKind.jsExtension.removePrefix("."))
            })
        } else {
            // The Kotlin compiler already emits the final module system (AMD/UMD/CommonJS wrappers),
            // so swc must treat the input as a script and not wrap it into a module once again.
            set("isModule", false)
        }
    }
}
