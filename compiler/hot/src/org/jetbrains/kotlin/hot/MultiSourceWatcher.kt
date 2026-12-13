/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.hot

import java.io.File

/**
 * The multi-unit source watcher: polls every unit's source roots, coalesces change
 * bursts (same debounce logic as the single-unit [SourceWatcher]) and reports WHICH
 * UNITS changed — the wave then recompiles exactly those, and the wave's propagation
 * logic takes care of their dependents.
 *
 * Polling (rather than inotify/WatchService) is deliberate, as in the single-unit
 * daemon: identical behavior on network filesystems, atomic-replace-safe, and
 * microseconds for project-sized source sets.
 */
class MultiSourceWatcher(
    /** Unit name → its watch roots (directories and files). */
    private val units: Map<String, List<File>>,
    private val debounceMs: Long,
    private val pollMs: Long,
) {
    private var snapshot: Map<String, Map<String, String>> = scan()

    private fun scan(): Map<String, Map<String, String>> =
        units.mapValues { entry ->
            val result = HashMap<String, String>()
            for (root in entry.value) {
                if (!root.exists()) {
                    result[root.path] = "<missing>"
                    continue
                }
                if (root.isFile) {
                    result[root.path] = root.stamp()
                    continue
                }
                root.walkTopDown()
                    .filter { it.isFile && it.extension in WATCHED_EXTENSIONS }
                    .forEach { result[it.path] = it.stamp() }
            }
            result
        }

    private fun File.stamp(): String = "${length()}-${lastModified()}"

    /**
     * Blocks until at least one unit's tree differs from its last reported state and
     * everything has been stable for the debounce period. Returns unit name → the
     * changed, added or removed paths.
     */
    fun awaitChange(): Map<String, Set<String>> {
        while (true) {
            Thread.sleep(pollMs)
            var current = scan()
            if (current == snapshot) continue

            // Debounce: wait for the burst of saves to settle.
            while (true) {
                Thread.sleep(debounceMs)
                val again = scan()
                if (again == current) break
                current = again
            }

            val changed = HashMap<String, Set<String>>()
            for (unitEntry in current.entries) {
                val unit = unitEntry.key
                val files = unitEntry.value
                val before = snapshot[unit] ?: continue
                val diffs = buildSet {
                    for (fileEntry in files.entries) {
                        if (before[fileEntry.key] != fileEntry.value) add(fileEntry.key)
                    }
                    for (path in before.keys) {
                        if (path !in files) add(path)
                    }
                }
                if (diffs.isNotEmpty()) changed[unit] = diffs
            }
            snapshot = current
            if (changed.isNotEmpty()) return changed
        }
    }

    companion object {
        private val WATCHED_EXTENSIONS = setOf("kt", "kts", "java")
    }
}
