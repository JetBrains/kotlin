/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.hot

import java.io.File

/**
 * Polling source watcher. Polling (rather than inotify/WatchService) is deliberate: it behaves
 * identically on network filesystems, survives atomic-replace saves (`sed -i`, editors writing
 * temp files + rename), and costs microseconds for module-sized source sets.
 *
 * A change burst is coalesced: once a difference is seen, the watcher keeps polling until the
 * tree stays stable for [debounceMs], and only then reports one change set.
 */
class SourceWatcher(
    private val roots: List<File>,
    private val debounceMs: Long,
    private val pollMs: Long,
) {
    private var snapshot: Map<String, String> = scan()

    private fun scan(): Map<String, String> {
        val result = HashMap<String, String>()
        for (root in roots) {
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
        return result
    }

    private fun File.stamp(): String = "${length()}-${lastModified()}"

    /**
     * Blocks until the watched tree differs from its last reported state and has been stable for
     * the debounce period. Returns the paths that were added, changed or removed since then.
     */
    fun awaitChange(): Set<String> {
        while (true) {
            Thread.sleep(pollMs)
            val current = scan()
            if (current == snapshot) continue

            // Debounce: wait for the burst of saves to settle.
            var stable = current
            while (true) {
                Thread.sleep(debounceMs)
                val again = scan()
                if (again == stable) break
                stable = again
            }

            val changed = buildSet {
                for (entry in stable) {
                    if (snapshot[entry.key] != entry.value) add(entry.key)
                }
                for (path in snapshot.keys) {
                    if (path !in stable) add(path)
                }
            }
            snapshot = stable
            return changed
        }
    }

    companion object {
        private val WATCHED_EXTENSIONS = setOf("kt", "kts", "java")
    }
}
