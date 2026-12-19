/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.projectStructure

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.api.standalone.internals.KaInternalsProvider

/**
 * A reference to a [KaModule] which is declared in a [KaProjectStructureBuilder].
 * The underlying module is only created when the [KaEnvironment][org.jetbrains.kotlin.analysis.api.standalone.KaEnvironment] is built.
 *
 * Handles make it possible to refer to modules before they exist: to declare a dependency on a module which is declared later (including
 * cyclic dependencies), and to get the module after the environment is built.
 *
 * Module declarations such as [KaProjectStructureBuilder.sourceModule] return a handle. A handle can also be created in advance with
 * [new] and passed to a declaration overload with a `handle` parameter. Each handle can be used to declare only one module.
 */
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaModuleHandle<out T : KaModule> {
    /**
     * Whether the handle has been registered, which is the case once the handle is used with a module builder
     * in [KaProjectStructureBuilder].
     *
     * Note that [isDeclared] doesn't reflect whether the [module] is available yet.
     * E.g., inside [KaEnvironmentBuilder][org.jetbrains.kotlin.analysis.api.standalone.KaEnvironmentBuilder], the handle might be
     * declared, while the module is only constructed when the corresponding environment is built.
     */
    public val isDeclared: Boolean

    /**
     * The module of the handle, or `null` if it isn't available yet.
     *
     * @see isDeclared
     */
    public val module: T?

    public companion object {
        /**
         * Creates a handle which isn't associated with a module yet. Its module is declared by passing the handle to a declaration
         * overload with a `handle` parameter during the [KaEnvironment][org.jetbrains.kotlin.analysis.api.standalone.KaEnvironment]
         * construction, for example, [KaProjectStructureBuilder.sourceModule].
         *
         * The type argument determines which declaration accepts the handle. For example, a `KaModuleHandle<KaSourceModule>` can only be
         * used to declare a source module.
         */
        public fun <T : KaModule> new(): KaModuleHandle<T> = KaInternalsProvider.instance.createModuleHandle()
    }
}
