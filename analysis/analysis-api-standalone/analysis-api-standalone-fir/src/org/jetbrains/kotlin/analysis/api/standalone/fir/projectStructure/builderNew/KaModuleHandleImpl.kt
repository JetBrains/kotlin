/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.builderNew

import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.api.standalone.projectStructure.KaModuleHandle

/**
 * A [KaModuleHandle] goes through three states:
 *
 * 1. Created: the handle is not declared in any project structure yet.
 * 2. Declared: a module builder for the handle is registered in [owner], but the module doesn't exist yet. [isDeclared] is `true`.
 * 3. Bound: the module is built and available as [module].
 *
 * A handle can be declared only once. If building the environment fails, the handle is [reset] to the created state.
 */
internal class KaModuleHandleImpl<T : KaModule> : KaModuleHandle<T> {
    var owner: KaProjectStructureBuilderImpl? = null
        private set

    /**
     * The name of the declared module, which is only used in [toString].
     */
    private var moduleName: String? = null

    private var boundModule: T? = null

    override val isDeclared: Boolean
        get() = owner != null

    override val module: T?
        get() = boundModule

    fun declareIn(owner: KaProjectStructureBuilderImpl, moduleName: String) {
        require(this.owner == null) { "The module handle has already been used to declare a module" }
        this.owner = owner
        this.moduleName = moduleName
    }

    fun bind(module: T) {
        boundModule = module
    }

    fun reset() {
        owner = null
        moduleName = null
        boundModule = null
    }

    override fun toString(): String {
        val state = when {
            module != null -> "constructed"
            isDeclared -> "declared"
            else -> "not declared"
        }
        return if (moduleName != null) "KaModuleHandle($state, '$moduleName')" else "KaModuleHandle($state)"
    }
}

internal fun <T : KaModule> KaModuleHandle<T>.asImpl(): KaModuleHandleImpl<T> {
    require(
        this is KaModuleHandleImpl<T>,
    ) { "Module handles must be created by the Analysis API, but got `${this::class.simpleName}`" }

    return this
}
