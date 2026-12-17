/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.builderNew

import com.intellij.core.CoreApplicationEnvironment
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import org.jetbrains.kotlin.analysis.api.projectStructure.KaLibraryModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaScriptModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaSourceModule
import org.jetbrains.kotlin.analysis.api.standalone.StandaloneWorkaroundApi
import org.jetbrains.kotlin.analysis.api.standalone.projectStructure.*
import org.jetbrains.kotlin.platform.TargetPlatform
import org.jetbrains.kotlin.platform.jvm.JvmPlatforms
import java.nio.file.Path

/**
 * Collects the module builders. The modules are only created in [build], after all modules are declared. See [KaModuleBuilderBase].
 */
internal class KaProjectStructureBuilderImpl(
    val coreApplicationEnvironment: CoreApplicationEnvironment,
    val project: Project,
) : KaProjectStructureBuilder {
    /**
     * The defaults of one `projectStructure` call. A module builder captures the defaults of the call in which it's declared and reads
     * them when the environment is built, so later changes in the same call still apply to it.
     */
    class BlockDefaults {
        var targetPlatform: TargetPlatform = JvmPlatforms.defaultJvmPlatform

        @StandaloneWorkaroundApi
        var libraryScopeConstructionMode: StandaloneLibraryScopeConstructionMode = StandaloneLibraryScopeConstructionMode.ParentTraversal

        val languageVersionBuilder: KaLanguageVersionBuilderImpl = KaLanguageVersionBuilderImpl(defaults = null)
    }

    /**
     * The defaults of the current `projectStructure` call.
     * [KaEnvironmentBuilderImpl][org.jetbrains.kotlin.analysis.api.standalone.fir.KaEnvironmentBuilderImpl] replaces them at the start of
     * each call.
     */
    var blockDefaults: BlockDefaults = BlockDefaults()

    override var defaultTargetPlatform: TargetPlatform
        get() = blockDefaults.targetPlatform
        set(value) {
            blockDefaults.targetPlatform = value
        }

    @StandaloneWorkaroundApi
    override var defaultLibraryScopeConstructionMode: StandaloneLibraryScopeConstructionMode
        get() = blockDefaults.libraryScopeConstructionMode
        set(value) {
            blockDefaults.libraryScopeConstructionMode = value
        }

    override fun defaultLanguageVersion(init: KaLanguageVersionBuilder.() -> Unit) {
        blockDefaults.languageVersionBuilder.init()
    }

    private val moduleBuilders: MutableList<KaModuleBuilderBase<*>> = mutableListOf()

    override fun libraryModule(name: String, init: KaLibraryModuleBuilder.() -> Unit): KaModuleHandle<KaLibraryModule> =
        libraryModule(name, KaModuleHandleImpl(), init)

    override fun libraryModule(
        name: String,
        handle: KaModuleHandle<KaLibraryModule>,
        init: KaLibraryModuleBuilder.() -> Unit,
    ): KaModuleHandle<KaLibraryModule> = declare(KaLibraryModuleBuilderImpl(this, handle.asImpl(), name), init)

    override fun scriptModule(path: Path, init: KaScriptModuleBuilder.() -> Unit): KaModuleHandle<KaScriptModule> =
        scriptModule(path, KaModuleHandleImpl(), init)

    override fun scriptModule(
        path: Path,
        handle: KaModuleHandle<KaScriptModule>,
        init: KaScriptModuleBuilder.() -> Unit,
    ): KaModuleHandle<KaScriptModule> = scriptModule(findScriptVirtualFile(path), handle, init)

    override fun scriptModule(file: VirtualFile, init: KaScriptModuleBuilder.() -> Unit): KaModuleHandle<KaScriptModule> =
        scriptModule(file, KaModuleHandleImpl(), init)

    override fun scriptModule(
        file: VirtualFile,
        handle: KaModuleHandle<KaScriptModule>,
        init: KaScriptModuleBuilder.() -> Unit,
    ): KaModuleHandle<KaScriptModule> = declare(KaScriptModuleBuilderImpl(this, handle.asImpl(), findScriptFile(project, file)), init)

    override fun sourceModule(name: String, init: KaSourceModuleBuilder.() -> Unit): KaModuleHandle<KaSourceModule> =
        sourceModule(name, KaModuleHandleImpl(), init)

    override fun sourceModule(
        name: String,
        handle: KaModuleHandle<KaSourceModule>,
        init: KaSourceModuleBuilder.() -> Unit,
    ): KaModuleHandle<KaSourceModule> = declare(KaSourceModuleBuilderImpl(this, handle.asImpl(), name), init)

    private fun <M : KaModule, B : KaModuleBuilderBase<M>> declare(builder: B, init: B.() -> Unit): KaModuleHandle<M> {
        builder.handle.declareIn(this, builder.debugName)
        moduleBuilders.add(builder)
        builder.init()
        return builder.handle
    }

    /**
     * Builds all declared modules and returns them together with their library sources.
     */
    fun build(): List<KaModule> {
        val modules = moduleBuilders.map { it.build() }
        moduleBuilders.forEach { it.resolveDependencies() }

        return modules.flatMap { module ->
            listOfNotNull(module, (module as? KaLibraryModule)?.librarySources)
        }
    }

    /**
     * Returns all declared handles to their initial state. Used when building the environment fails, so the handles can be declared again.
     */
    fun resetHandles() {
        moduleBuilders.forEach { it.handle.reset() }
    }
}
