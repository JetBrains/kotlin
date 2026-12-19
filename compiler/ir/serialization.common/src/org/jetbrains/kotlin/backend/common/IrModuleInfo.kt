/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.common

import org.jetbrains.kotlin.backend.common.serialization.KotlinIrLinker
import org.jetbrains.kotlin.backend.common.serialization.kotlinLibrary
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.util.SymbolTable
import org.jetbrains.kotlin.library.KotlinLibrary
import org.jetbrains.kotlin.utils.newHashMapWithExpectedSize

/**
 * The representation of a module that is being compiled.
 */
data class IrModuleInfo(
    val module: IrModuleFragment,
    val dependencies: IrModuleDependencies,
    val bultins: IrBuiltIns,
    val symbolTable: SymbolTable,
    val deserializer: KotlinIrLinker,
)

/**
 * The dependencies of [IrModuleInfo]
 *
 * @property allDependencies All the dependencies.
 * @property fragmentNames The mapping from [IrModuleFragment] to its name. Used only in Kotlin/JS.
 */
data class IrModuleDependencies(
    val allDependencies: List<IrModuleFragment>,
    val fragmentNames: Map<IrModuleFragment, String> = emptyMap()
) {
    init {
        val extraFragments = fragmentNames.keys - allDependencies.toSet()
        require(extraFragments.isEmpty()) {
            buildString {
                appendLine("The set of module fragments in 'fragmentNames' is wider than in 'allDependencies'.")
                appendLine()
                appendLine("Extra fragments in 'fragmentNames' (${extraFragments.size}):")
                extraFragments.map { it.name }.sorted().joinTo(this, separator = "\n") { "- $it" }
            }
        }
    }
}

/**
 * Sort [IrModuleDependencies.allDependencies] in the reverse topological order according to [klibDag].
 *
 * In general, the IR linker is capable to track the dependencies between modules through the deserialized IR. But it sees
 * only the dependencies that it has visited during the deserialization. E.g. for a library that is deserialized only partially
 * some of the dependencies might be missed, and the order computed by the IR linker might be wrong.
 * To be safe and consistent, we have to sort the modules according to [KlibDAG], which is computed without the involvement of IR linker.
 *
 * Note: The modules that are backed by a library, which is not in [klibDag], are dropped. The modules that are not backed
 * by any library go the last, in their original order.
 */
fun IrModuleDependencies.reverseTopoSortUsingKlibDAG(klibDag: KlibDAG): IrModuleDependencies {
    val libraryToModule = newHashMapWithExpectedSize<KotlinLibrary, IrModuleFragment>(allDependencies.size)
    val modulesWithoutLibraryInOriginalOrder = ArrayList<IrModuleFragment>(2)

    for (module in allDependencies) {
        when (val library = module.kotlinLibrary) {
            null -> modulesWithoutLibraryInOriginalOrder += module
            else -> libraryToModule[library] = module
        }
    }

    val sortedModules = ArrayList<IrModuleFragment>(allDependencies.size)

    klibDag.librariesReverseTopoSorted.mapNotNullTo(sortedModules, libraryToModule::get)
    sortedModules += modulesWithoutLibraryInOriginalOrder

    return copy(allDependencies = sortedModules)
}
