/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm

import org.jetbrains.kotlin.load.kotlin.JvmPackagePartProviderBase
import org.jetbrains.kotlin.metadata.deserialization.MetadataVersion
import org.jetbrains.kotlin.metadata.jvm.JvmModuleProtoBuf
import org.jetbrains.kotlin.metadata.jvm.deserialization.ModuleMapping
import org.jetbrains.kotlin.metadata.jvm.deserialization.serializeToByteArray
import org.jetbrains.kotlin.serialization.deserialization.DeserializationConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Package part providers that share the parsed `.kotlin_module` mappings of a root do not change them when they look up packages. */
class SharedModuleMappingsTest {
    private class Provider(mappings: List<ModuleMapping>) : JvmPackagePartProviderBase<String>() {
        override val deserializationConfiguration: DeserializationConfiguration get() = DeserializationConfiguration.Default
        override val loadedModules: MutableList<ModuleMappingInfo<String>> =
            mappings.mapIndexedTo(mutableListOf()) { index, mapping -> ModuleMappingInfo("root", mapping, "module$index") }
    }

    private fun mapping(packageFqName: String, part: String): ModuleMapping {
        val bytes = JvmModuleProtoBuf.Module.newBuilder()
            .addPackageParts(JvmModuleProtoBuf.PackageParts.newBuilder().setPackageFqName(packageFqName).addShortClassName(part))
            .build()
            .serializeToByteArray(MetadataVersion.INSTANCE, flags = 0)
        return ModuleMapping.loadModuleMapping(bytes, part, skipMetadataVersionCheck = false, isJvmPackageNameSupported = true) {}
    }

    @Test
    fun partsOfMappingsOfOneRootAreMergedIntoACopy() {
        val first = mapping("p", "FirstKt")
        val second = mapping("p", "SecondKt")
        val providers = List(2) { Provider(listOf(first, second)) }

        for (provider in providers) {
            assertEquals(listOf("p/FirstKt", "p/SecondKt"), provider.findPackageParts("p"))
        }
        assertEquals(setOf("p/FirstKt"), first.findPackageParts("p")?.parts)
        assertEquals(setOf("p/SecondKt"), second.findPackageParts("p")?.parts)
    }
}
