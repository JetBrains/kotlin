/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.projectStructure

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.api.standalone.KaEnvironmentDsl
import org.jetbrains.kotlin.platform.TargetPlatform

/**
 * The settings shared by all module builders of a [KaProjectStructureBuilder].
 *
 * ### Module Dependencies
 *
 * Module dependencies are declared with [module handles][KaModuleHandle]. The module of a handle may be declared after the dependency,
 * including in another [projectStructure][org.jetbrains.kotlin.analysis.api.standalone.KaEnvironmentBuilder.projectStructure] call of the
 * same environment. When the environment is built, an [IllegalArgumentException] is thrown if the module of a dependency isn't declared
 * in the same environment, or if a module depends on itself.
 */
@KaExperimentalApi
@KaEnvironmentDsl
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaModuleBuilder {
    /**
     * The target platform of the module.
     *
     * If it isn't set, the module uses the [KaProjectStructureBuilder.defaultTargetPlatform] of the `projectStructure` call in which it's
     * declared. The default is applied when the environment is built, so later changes to the default in the same call also affect this
     * module.
     */
    public var targetPlatform: TargetPlatform

    /**
     * Adds a [regular dependency][KaModule.directRegularDependencies] on the module of the [module] handle.
     */
    public fun regularDependency(module: KaModuleHandle<KaModule>)

    /**
     * Adds a [regular dependency][KaModule.directRegularDependencies] on the module of the handle returned by [module].
     */
    public fun regularDependency(module: KaProjectStructureBuilder.() -> KaModuleHandle<KaModule>)

    /**
     * Adds a [dependsOn dependency][KaModule.directDependsOnDependencies] on the module of the [module] handle.
     */
    public fun dependsOnDependency(module: KaModuleHandle<KaModule>)

    /**
     * Adds a [dependsOn dependency][KaModule.directDependsOnDependencies] on the module of the handle returned by [module].
     */
    public fun dependsOnDependency(module: KaProjectStructureBuilder.() -> KaModuleHandle<KaModule>)

    /**
     * Adds a [friend dependency][KaModule.directFriendDependencies] on the module of the [module] handle.
     */
    public fun friendDependency(module: KaModuleHandle<KaModule>)

    /**
     * Adds a [friend dependency][KaModule.directFriendDependencies] on the module of the handle returned by [module].
     */
    public fun friendDependency(module: KaProjectStructureBuilder.() -> KaModuleHandle<KaModule>)
}
