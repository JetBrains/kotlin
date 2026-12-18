/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.serialization

import org.jetbrains.kotlin.backend.common.serialization.kotlinLibrary
import org.jetbrains.kotlin.backend.konan.cache.CachedLibraries
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.path
import org.jetbrains.kotlin.ir.util.getPackageFragment
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.library.KotlinLibrary
import org.jetbrains.kotlin.library.metadata.isCInteropLibrary

/**
 * A wrapper class around [KonanIrLinker] that provides access to [KonanPartialModuleDeserializer].
 * Usually this is needed to access data stored in compiler caches like class layout information.
 */
internal class ModuleDeserializerProvider(
        private val librariesBeingCached: Map<KotlinLibrary, PartialCacheInfo>,
        private val cachedLibraries: CachedLibraries,
        private val linker: KonanIrLinker,
) {
    /**
     * @return a [KonanPartialModuleDeserializer] for the klib that contains the given [declaration]. Null if the [declaration] is a part
     * of a library currently being cached, or it is from cinterop library.
     */
    fun getDeserializerOrNull(declaration: IrDeclaration): KonanPartialModuleDeserializer? {
        val packageFragment = declaration.getPackageFragment()
        val klib = packageFragment.module.kotlinLibrary
        val libraryBeingCached = librariesBeingCached[klib]
        val isFromLibraryBeingCached = klib != null && libraryBeingCached?.klib == klib
        val declarationBeingCached = packageFragment is IrFile && isFromLibraryBeingCached
                && libraryBeingCached.strategy.contains(packageFragment.path)
        return if (klib != null
                && !klib.isCInteropLibrary()
                // Only libraries participating in this compilation may have incomplete caches.
                && cachedLibraries.isLibraryCached(klib, allowIncomplete = isFromLibraryBeingCached)
                && !declarationBeingCached
        ) {
            linker.findKonanModuleDeserializer(klib) ?: error("No module deserializer for ${declaration.render()}")
        } else {
            null
        }
    }

    /**
     * @return a [KonanPartialModuleDeserializer] for the corresponding [library]. Null if it is a cinterop library.
     */
    fun getDeserializerOrNull(library: KotlinLibrary): KonanPartialModuleDeserializer? {
        return linker.findKonanModuleDeserializer(library)
    }
}
