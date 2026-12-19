/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.projectStructure

import com.intellij.openapi.vfs.VirtualFile
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.projectStructure.KaLibraryModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaScriptModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaSourceModule
import org.jetbrains.kotlin.analysis.api.standalone.KaEnvironmentDsl
import org.jetbrains.kotlin.analysis.api.standalone.StandaloneWorkaroundApi
import org.jetbrains.kotlin.platform.TargetPlatform
import java.nio.file.Path

/**
 * Declares the modules of a [KaEnvironment][org.jetbrains.kotlin.analysis.api.standalone.KaEnvironment]
 * in [KaEnvironmentBuilder][org.jetbrains.kotlin.analysis.api.standalone.KaEnvironmentBuilder].
 *
 * Each declaration runs its `init` block immediately and returns a [KaModuleHandle]. The modules themselves are only created when the
 * corresponding environment is built, so they are available through their handles afterward.
 *
 * The overloads with a `handle` parameter bound the module to the passed handle. They throw an
 * [IllegalArgumentException] if the handle has already been used to declare a module.
 */
@KaExperimentalApi
@KaEnvironmentDsl
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaProjectStructureBuilder {
    /**
     * The target platform of the modules declared in the same
     * [projectStructure][org.jetbrains.kotlin.analysis.api.standalone.KaEnvironmentBuilder.projectStructure] call which don't set their own
     * [KaModuleBuilder.targetPlatform].
     *
     * Default value is `JVM`.
     *
     * The value doesn't affect the modules declared in other calls.
     * Within a call, the value is read when the environment is built, so it also applies to the modules declared before the value is set.
     *
     * The modules which the Analysis API creates on its own, such as the built-ins module and not-under-content-root modules, always use
     * the default JVM platform.
     */
    public var defaultTargetPlatform: TargetPlatform

    /**
     * Configures, in [init], the default language version settings of the modules declared in the same
     * [projectStructure][org.jetbrains.kotlin.analysis.api.standalone.KaEnvironmentBuilder.projectStructure] call.
     *
     * A source or script module uses these defaults for everything which it doesn't set in its own `languageVersion` block:
     * [KaLanguageVersionBuilder.version], [KaLanguageVersionBuilder.apiVersion], the state of each language feature, and the value of
     * each analysis flag.
     *
     * Default value: the latest stable language version, the API version of that language version, and the default state of each
     * language feature and analysis flag.
     *
     * The defaults don't affect the modules declared in other calls. Within a call, the defaults are read when the environment is built,
     * so they also apply to the modules declared before the defaults are set. [defaultLanguageVersion] can be called several times in one
     * call. All of these calls configure the same defaults.
     */
    public fun defaultLanguageVersion(init: KaLanguageVersionBuilder.() -> Unit)

    /**
     * Declares a binary library module with the given [library name][KaLibraryModule.libraryName], configured by [init],
     * and returns a fresh [KaModuleHandle] for the constructed module.
     *
     * An SDK, such as the JDK, is a library module as well (see [KaLibraryModuleBuilder.jdkRoot]).
     */
    public fun libraryModule(name: String, init: KaLibraryModuleBuilder.() -> Unit = {}): KaModuleHandle<KaLibraryModule>

    /**
     * Declares a binary library module with the given [library name][KaLibraryModule.libraryName] as the module of [handle], configured
     * by [init]. Returns [handle].
     *
     * @throws IllegalArgumentException if [handle] has already been used to declare a module.
     */
    public fun libraryModule(
        name: String,
        handle: KaModuleHandle<KaLibraryModule>,
        init: KaLibraryModuleBuilder.() -> Unit = {}
    ): KaModuleHandle<KaLibraryModule>

    /**
     * Declares a script module for the Kotlin script file at [path], configured by [init],
     * and returns a fresh [KaModuleHandle] for the constructed module.
     *
     * The script's [KtFile][org.jetbrains.kotlin.psi.KtFile] is available as [KaScriptModule.file] once the environment is built.
     *
     * Whether a file is a script is decided by its extension: any extension other than `.kt`, such as `.kts` or `.main.kts`.
     *
     * @throws IllegalArgumentException if there is no file at [path], or if the file isn't a Kotlin script.
     */
    public fun scriptModule(path: Path, init: KaScriptModuleBuilder.() -> Unit = {}): KaModuleHandle<KaScriptModule>

    /**
     * Declares a script module for the Kotlin script file at [path] as the module of [handle], configured by [init]. Returns [handle].
     *
     * The script's [KtFile][org.jetbrains.kotlin.psi.KtFile] is available as [KaScriptModule.file] once the environment is built.
     *
     * Whether a file is a script is decided by its extension: any extension other than `.kt`, such as `.kts` or `.main.kts`.
     *
     * @throws IllegalArgumentException if there is no file at [path], if the file isn't a Kotlin script,
     * or if [handle] has already been used to declare a module.
     */
    public fun scriptModule(
        path: Path,
        handle: KaModuleHandle<KaScriptModule>,
        init: KaScriptModuleBuilder.() -> Unit = {}
    ): KaModuleHandle<KaScriptModule>

    /**
     * Declares a script module for the Kotlin script [file], configured by [init],
     * and returns a fresh [KaModuleHandle] for the constructed module.
     *
     * The file must be a file on disk, in the local file system. T
     * The script's [KtFile][org.jetbrains.kotlin.psi.KtFile] is available as [KaScriptModule.file] once the environment is built.
     *
     * Whether a file is a script is decided by its extension: any extension other than `.kt`, such as `.kts` or `.main.kts`.
     *
     * @throws IllegalArgumentException if [file] isn't a valid file in the local file system, or if it isn't a Kotlin script.
     */
    public fun scriptModule(file: VirtualFile, init: KaScriptModuleBuilder.() -> Unit = {}): KaModuleHandle<KaScriptModule>

    /**
     * Declares a script module for the Kotlin script [file] as the module of [handle], configured by [init]. Returns [handle].
     *
     * The file must be a file on disk, in the local file system. T
     * The script's [KtFile][org.jetbrains.kotlin.psi.KtFile] is available as [KaScriptModule.file] once the environment is built.
     *
     * Whether a file is a script is decided by its extension: any extension other than `.kt`, such as `.kts` or `.main.kts`.
     *
     * @throws IllegalArgumentException if [file] isn't a valid file in the local file system, or if it isn't a Kotlin script,
     * or if [handle] has already been used to declare a module.
     */
    public fun scriptModule(
        file: VirtualFile,
        handle: KaModuleHandle<KaScriptModule>,
        init: KaScriptModuleBuilder.() -> Unit = {}
    ): KaModuleHandle<KaScriptModule>

    /**
     * Declares a source module with the given [name][KaSourceModule.name], configured by [init],
     * and returns a fresh [KaModuleHandle] for the constructed module.
     */
    public fun sourceModule(name: String, init: KaSourceModuleBuilder.() -> Unit = {}): KaModuleHandle<KaSourceModule>

    /**
     * Declares a source module with the given [name][KaSourceModule.name] as the module of [handle], configured by [init]. Returns [handle].
     */
    public fun sourceModule(
        name: String,
        handle: KaModuleHandle<KaSourceModule>,
        init: KaSourceModuleBuilder.() -> Unit = {}
    ): KaModuleHandle<KaSourceModule>

    /**
     * The [StandaloneLibraryScopeConstructionMode] of the library modules which don't set their own `libraryScopeConstructionMode`.
     *
     * The option is a **workaround** for exceptional cases. See [StandaloneLibraryScopeConstructionMode] for more information.
     *
     * The value applies to the library modules declared in the same
     * [projectStructure][org.jetbrains.kotlin.analysis.api.standalone.KaEnvironmentBuilder.projectStructure] call.
     *
     * Default value: [StandaloneLibraryScopeConstructionMode.ParentTraversal].
     *
     * The value doesn't affect the modules declared in other calls. Within a
     * call, the value is read when the environment is built, so it also applies to the modules declared before the value is set.
     */
    @StandaloneWorkaroundApi
    public var defaultLibraryScopeConstructionMode: StandaloneLibraryScopeConstructionMode
}
