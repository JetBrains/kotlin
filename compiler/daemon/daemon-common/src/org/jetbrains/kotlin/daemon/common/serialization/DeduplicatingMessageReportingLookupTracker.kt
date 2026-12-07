/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(ExperimentalBuildToolsApi::class)

package org.jetbrains.kotlin.daemon.common.serialization

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet
import org.jetbrains.kotlin.buildtools.api.ExperimentalBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.trackers.CompilerLookupTracker
import org.jetbrains.kotlin.utils.createStringInterner
import kotlin.collections.getOrPut

class DeduplicatingMessageReportingLookupTracker(val lookupTracker: CompilerLookupTracker) : CompilerLookupTracker {
    private val lookups =
        Object2ObjectOpenHashMap<String, MutableMap<CompilerLookupTracker.ScopeKind, MutableMap<String, MutableSet<String>>>>()
    private val interner = createStringInterner()

    override fun recordLookup(
        filePath: String,
        scopeFqName: String,
        scopeKind: CompilerLookupTracker.ScopeKind,
        name: String,
    ) {
        val internedSymbolFqName = interner.intern(scopeFqName)
        val internedName = interner.intern(name)
        lookups.getOrPut(filePath, ::Object2ObjectOpenHashMap)
            .getOrPut(scopeKind, ::Object2ObjectOpenHashMap)
            .getOrPut(internedSymbolFqName, ::ObjectOpenHashSet)
            .add(internedName)
    }

    override fun clear() {
        lookups.clear()
    }

    fun flush() {
        if (lookups.isEmpty()) return
        lookups.forEach { [filePath, lookupsByFile] ->
            lookupsByFile.forEach { [scopeKind, lookupsByScopeKind] ->
                lookupsByScopeKind.forEach { [scopeFqName, lookupsByScopeFqName] ->
                    lookupsByScopeFqName.forEach { lookupInfoOrString ->
                        lookupTracker.recordLookup(filePath, scopeFqName, scopeKind, lookupInfoOrString)
                    }
                }
            }
        }
        lookups.clear()
    }
}
