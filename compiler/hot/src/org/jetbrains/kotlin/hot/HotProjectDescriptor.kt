/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.hot

import java.io.File

/**
 * One compilation unit of a multi-unit hot project: the full argument list of a single
 * `kotlinc` invocation — sources as free arguments, `-cp` external libraries, plugins,
 * compiler options — plus the names of the units it depends on (see [HotProjectDescriptor]).
 *
 * The daemon injects the *outputs* of the [dependsOn] units (their compiled class
 * directories) into this unit's compile classpath automatically, so a unit's own
 * `args` describe only its external libraries; recompiles of an upstream unit are seen
 * by downstream units without any descriptor change.
 */
data class HotUnitDescriptor(
    /** Unique unit name; also used as the compiler module name default and in status docs. */
    val name: String,
    /** The exact arguments of this unit's compiler invocation (everything a `kotlinc` takes). */
    val args: List<String>,
    /** Names of units whose outputs this unit compiles against. */
    val dependsOn: List<String> = emptyList(),
)

/**
 * The startup configuration of the multi-unit hot compiler daemon:
 *
 *  - [libraries] — the global registry of binary dependencies (jars for the JVM target,
 *    klibs for a native one). The daemon parses each library once and keeps it resident
 *    for every compilation unit that references it;
 *  - [units] — one [HotUnitDescriptor] per compiler invocation, carrying its full
 *    argument list, plus the inter-unit dependency edges. Units are stored in
 *    topological order (dependencies first) — the order the daemon compiles and
 *    pushes them in.
 *
 * Descriptor format (JSON):
 *
 * ```json
 * {
 *   "libraries": ["/repo/libs/stdlib.jar"],
 *   "units": [
 *     {"name": "domain", "args": ["src/main/kt", "-module-name", "domain",
 *                                "-cp", "/repo/libs/stdlib.jar"], "dependsOn": []},
 *     {"name": "app",    "args": ["src/main/kt", "-module-name", "app",
 *                                "-cp", "/repo/libs/stdlib.jar:/repo/libs/ktor.jar"],
 *                       "dependsOn": ["domain"]}
 *   ]
 * }
 * ```
 *
 * Paths are interpreted like `kotlinc` would: relative to the daemon's working
 * directory. Both "units" and "dependsOn" may be omitted when empty.
 */
data class HotProjectDescriptor(
    val libraries: List<String>,
    val units: List<HotUnitDescriptor>,
) {
    companion object {
        const val LIBRARIES_FIELD = "libraries"
        const val UNITS_FIELD = "units"

        fun parse(text: String): HotProjectDescriptor {
            val doc = HotJson.parse(text)
            val root = doc as? Map<*, *> ?: error("The hot project descriptor must be a JSON object")

            val libraries = stringList(root, LIBRARIES_FIELD, allowMissing = true)

            val rawUnits = root[UNITS_FIELD] as? List<*>
                ?: error("The hot project descriptor has no \"$UNITS_FIELD\" array")
            val units = ArrayList<HotUnitDescriptor>(rawUnits.size)
            for (indexed in rawUnits.withIndex()) {
                val unit = indexed.value as? Map<*, *> ?: error("Unit #${indexed.index} is not a JSON object")
                units.add(readUnit(unit, indexed.index))
            }

            return finish(libraries, units)
        }

        /** Validates names, edges and acyclicity; returns the descriptor with units in topological order. */
        fun finish(libraries: List<String>, units: List<HotUnitDescriptor>): HotProjectDescriptor {
            require(units.isNotEmpty()) { "The hot project descriptor has no compilation units" }
            val byName = LinkedHashMap<String, HotUnitDescriptor>()
            for (unit in units) {
                require(unit.name.isNotBlank()) { "A compilation unit has an empty name" }
                require(unit.args.isNotEmpty()) { "Unit '${unit.name}' has no compiler arguments" }
                require(unit.name !in byName) { "Duplicate compilation unit name '${unit.name}'" }
                byName[unit.name] = unit
            }
            for (unit in units) {
                for (dep in unit.dependsOn) {
                    require(dep in byName) {
                        "Unit '${unit.name}' depends on unknown unit '$dep' (known: ${byName.keys.joinToString()})"
                    }
                }
            }
            return HotProjectDescriptor(libraries, topologicalOrder(byName))
        }

        private fun readUnit(unit: Map<*, *>, index: Int): HotUnitDescriptor {
            val name = unit["name"] as? String ?: error("Unit #$index has no \"name\" string")
            val args = stringList(unit, "args", allowMissing = false)
            val dependsOn = stringList(unit, "dependsOn", allowMissing = true)
            return HotUnitDescriptor(name, args, dependsOn)
        }

        private fun stringList(obj: Map<*, *>, key: String, allowMissing: Boolean): List<String> {
            val raw = obj[key] ?: return if (allowMissing) emptyList() else error("\"$key\" is missing")
            val list = raw as? List<*> ?: error("\"$key\" must be an array of strings")
            return list.mapIndexed { i, v ->
                (v as? String) ?: error("\"$key\"[$i] is not a string")
            }
        }

        /** Dependencies-first order; a dependency cycle is a hard startup error. */
        private fun topologicalOrder(byName: Map<String, HotUnitDescriptor>): List<HotUnitDescriptor> {
            val ordered = ArrayList<HotUnitDescriptor>(byName.size)
            val state = HashMap<String, Int>() // 0 = unvisited, 1 = visiting, 2 = done
            fun visit(name: String, path: MutableList<String>) {
                when (state[name]) {
                    2 -> return
                    1 -> error(
                        "Compilation unit dependency cycle: " +
                                (path.dropWhile { it != name } + name).joinToString(" -> ")
                    )
                }
                state[name] = 1
                path.add(name)
                for (dep in byName.getValue(name).dependsOn) visit(dep, path)
                path.removeAt(path.lastIndex)
                state[name] = 2
                ordered.add(byName.getValue(name))
            }
            for (name in byName.keys) visit(name, mutableListOf())
            return ordered
        }
    }
}

/** Loads and parses the descriptor file; a missing or malformed file is a startup error. */
internal fun readHotProjectDescriptor(file: File): HotProjectDescriptor =
    HotProjectDescriptor.parse(
        file.takeIf { it.isFile }?.readText()
            ?: error("Hot project descriptor not found: ${file.absolutePath}")
    )
