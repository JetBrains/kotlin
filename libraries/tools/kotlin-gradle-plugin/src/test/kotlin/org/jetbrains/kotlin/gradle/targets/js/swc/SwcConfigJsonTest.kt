/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.js.swc

import com.google.gson.Gson
import org.jetbrains.kotlin.gradle.internal.json.KgpJson
import org.jetbrains.kotlin.js.config.ModuleKind
import org.jetbrains.kotlin.platform.js.SwcConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SwcConfigJsonTest {
    @Test
    fun `the swcrc matches the config the compiler tests use`() {
        for (moduleKind in ModuleKind.entries) {
            for (flag in listOf(true, false)) {
                val expected = SwcConfig.getConfigWhen(flag, "es2015", !flag, moduleKind)
                val actual = SwcConfigJson.of(flag, "es2015", !flag, moduleKind)
                assertEquals(
                    KgpJson.default.parseToJsonElement(Gson().toJson(expected)),
                    KgpJson.default.encodeToJsonElement(SwcConfigJson.serializer(), actual),
                    "module kind $moduleKind, source maps $flag",
                )
            }
        }
    }
}
