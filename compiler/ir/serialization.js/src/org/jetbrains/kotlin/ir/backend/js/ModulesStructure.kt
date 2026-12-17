/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.backend.js

import org.jetbrains.kotlin.backend.common.KlibDAG
import org.jetbrains.kotlin.backend.common.LoadedKlibs
import org.jetbrains.kotlin.backend.common.buildKlibDAG
import org.jetbrains.kotlin.builtins.KotlinBuiltIns
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.LanguageVersionSettings
import org.jetbrains.kotlin.config.languageVersionSettings
import org.jetbrains.kotlin.descriptors.ModuleDescriptor
import org.jetbrains.kotlin.descriptors.impl.ModuleDescriptorImpl
import org.jetbrains.kotlin.library.KotlinLibrary
import org.jetbrains.kotlin.library.isJsStdlib
import org.jetbrains.kotlin.library.isWasmStdlib
import org.jetbrains.kotlin.library.metadata.DeserializedKlibModuleOrigin
import org.jetbrains.kotlin.library.metadata.KlibModuleOrigin
import org.jetbrains.kotlin.library.uniqueName
import org.jetbrains.kotlin.name.Name.special
import org.jetbrains.kotlin.platform.js.JsPlatforms
import org.jetbrains.kotlin.storage.LockBasedStorageManager

class ModulesStructure(
    val mainModulePath: String,
    val compilerConfiguration: CompilerConfiguration,
    val klibs: LoadedKlibs,
) {
    private val languageVersionSettings: LanguageVersionSettings = compilerConfiguration.languageVersionSettings

    /**
     * The DAG of dependencies between [klibs]. It is computed without the involvement of IR linker,
     * and is supposed to be used for sorting IR modules in the reverse topological order.
     */
    val klibDag: KlibDAG by lazy { compilerConfiguration.buildKlibDAG(klibs.all) }

    private val storageManager: LockBasedStorageManager = LockBasedStorageManager("ModulesStructure")
    private var runtimeModule: ModuleDescriptorImpl? = null

    // TODO: these are roughly equivalent to KlibResolvedModuleDescriptorsFactoryImpl. Refactor me.
    val descriptors: Map<KotlinLibrary, ModuleDescriptor>
        field = mutableMapOf<KotlinLibrary, ModuleDescriptorImpl>()

    init {
        val descriptors = klibs.all.map { getModuleDescriptorImpl(it) }
        val friendDescriptors = klibs.friends.mapTo(mutableSetOf(), ::getModuleDescriptorImpl)
        descriptors.forEach { descriptor ->
            descriptor.setDependencies(descriptors, friendDescriptors)
        }
    }

    private fun getModuleDescriptorImpl(current: KotlinLibrary): ModuleDescriptorImpl {
        if (current in descriptors) {
            return descriptors.getValue(current)
        }

        val isBuiltIns = current.isJsStdlib || current.isWasmStdlib

        val moduleName = special("<${current.uniqueName}>")
        val moduleOrigin = DeserializedKlibModuleOrigin(current)
        val builtInsToUse = runtimeModule?.builtIns ?: object : KotlinBuiltIns(storageManager) {}
        val md = ModuleDescriptorImpl(
            moduleName,
            storageManager,
            builtInsToUse,
            capabilities = mapOf(KlibModuleOrigin.CAPABILITY to moduleOrigin),
            platform = JsPlatforms.defaultJsPlatform
        )

        if (runtimeModule?.builtIns == null) {
            builtInsToUse.builtInsModule = md
        }

        if (isBuiltIns) runtimeModule = md
        descriptors[current] = md

        return md
    }

    fun getModuleDescriptor(current: KotlinLibrary): ModuleDescriptor =
        getModuleDescriptorImpl(current)
}
