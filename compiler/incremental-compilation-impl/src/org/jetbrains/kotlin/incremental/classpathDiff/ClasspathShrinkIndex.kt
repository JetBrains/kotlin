/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.incremental.classpathDiff

import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.resolve.jvm.JvmClassName
import org.jetbrains.kotlin.utils.newHashMapWithExpectedSize

/**
 * An index over all the classes of a classpath: normalized fqn -> accessible snapshot.
 * The main purpose is to provide a fast lookup for impact analysis:
 * - "Give me all class ids for classes that look like $specific_package.$specific_name"
 *
 * It works over already deduplicated classpath (so no jar1.Fqn1, jar2.Fqn1) and supposed to be used only from [ClasspathSnapshotShrinker].
 *
 * #### Name normalization
 * Index is used for impact analysis: lookup -> class id.
 * The index itself cannot use class id for two reasons:
 * - The lookup itself is not a class id (e.g. it's by its nature ambiguous and scoped)
 * - Different impacts use different representations (e.g. supertypes are `/`-`$` based, fqns are `.` based etc.)
 *
 * Three types of input:
 * - the fully-qualified name of a [ClassId] (`a.b.Outer.Inner`),
 * - a JVM internal name (`a/b/Outer$Inner`), which is how supertypes are stored,
 * - a lookup symbol joined as `scope.name` (`a.b.Outer` + `Inner`).
 *
 * The key is lossy (and ambiguous) by design, asking for a key gets a set of **candidates**.
 * Classes are provided to the callbacks of this class in the order they have in the classpath.
 */
internal class ClasspathShrinkIndex(private val classes: List<AccessibleClassSnapshot>) {

    val packageInfos: List<PackageInfoClassSnapshot>
    val moduleInfos: List<ModuleInfoClassSnapshot>

    // normalized name -> idx in classes. Needed to preserve a classpath order
    private val positionsByNormalizedName = newHashMapWithExpectedSize<String, MutableList<Int>>(classes.size)

    // Package-scoped classes: package facades, multifile classes and `package-info`s.
    private val packageLevelClassesByPackage = HashMap<String, MutableList<AccessibleClassSnapshot>>()
    private val moduleInfosByPackage = HashMap<String, MutableList<ModuleInfoClassSnapshot>>()

    init {
        val packageInfos = mutableListOf<PackageInfoClassSnapshot>()
        val moduleInfos = mutableListOf<ModuleInfoClassSnapshot>()

        fun addPackageLevelClass(clazz: AccessibleClassSnapshot) {
            packageLevelClassesByPackage.addToBucket(clazz.classId.packageFqName.asString(), clazz)
        }

        classes.forEachIndexed { position, clazz ->
            positionsByNormalizedName.addToBucket(normalize(clazz.classId.fqNameString()), position)
            when (clazz) {
                is RegularKotlinClassSnapshot, is JavaClassSnapshot -> {
                    // Found by name only
                }
                is PackageFacadeKotlinClassSnapshot, is MultifileClassKotlinClassSnapshot -> {
                    addPackageLevelClass(clazz)
                }
                is PackageInfoClassSnapshot -> {
                    addPackageLevelClass(clazz)
                    packageInfos.add(clazz)
                }
                is ModuleInfoClassSnapshot -> {
                    moduleInfos.add(clazz)
                    for (pkg in clazz.packages) {
                        moduleInfosByPackage.addToBucket(pkg.asString(), clazz)
                    }
                }
            }
        }
        this.packageInfos = packageInfos
        this.moduleInfos = moduleInfos
    }

    /**
     * Provides the classes whose fully-qualified name *may* be the given one.
     * [name] can be a fully-qualified name or a JVM internal name, in general it's
     * something build from a lookup symbol.
     */
    fun forEachCandidate(name: String, action: (AccessibleClassSnapshot) -> Unit) {
        forEachCandidatePosition(name) { position -> action(classes[position]) }
    }

    fun forEachClassWithId(classId: ClassId, action: (AccessibleClassSnapshot) -> Unit) {
        forEachPositionOfClassWithId(classId) { position -> action(classes[position]) }
    }

    /**
     *  Returns the classes that have one of the given [classIds], in the order they have in the classpath.
     */
    fun getClassesWithIds(classIds: Set<ClassId>): List<AccessibleClassSnapshot> {
        val positions = ArrayList<Int>(classIds.size)
        for (classId in classIds) {
            forEachPositionOfClassWithId(classId) { position -> positions.add(position) }
        }
        positions.sort()
        return positions.map { classes[it] }
    }

    /**
     * Returns the [ClassId] of the class with the given JVM name, or `null`.
     *
     * If different [ClassId]s map to the same JVM name, the last one is returned.
     */
    fun findClassId(jvmClassName: JvmClassName): ClassId? {
        val internalName = jvmClassName.internalName
        var result: ClassId? = null
        forEachCandidate(internalName) { clazz ->
            if (JvmClassName.internalNameByClassId(clazz.classId) == internalName) result = clazz.classId
        }
        return result
    }

    fun forEachPackageLevelClass(packageName: String, action: (AccessibleClassSnapshot) -> Unit) {
        packageLevelClassesByPackage[packageName]?.forEach(action)
    }

    fun forEachModuleInfoOfPackage(packageName: String, action: (ModuleInfoClassSnapshot) -> Unit) {
        moduleInfosByPackage[packageName]?.forEach(action)
    }

    private inline fun forEachCandidatePosition(name: String, action: (position: Int) -> Unit) {
        positionsByNormalizedName[normalize(name)]?.forEach(action)
    }

    private inline fun forEachPositionOfClassWithId(classId: ClassId, action: (position: Int) -> Unit) {
        forEachCandidatePosition(classId.fqNameString()) { position ->
            if (classes[position].classId == classId) {
                action(position)
            }
        }
    }

    private fun ClassId.fqNameString(): String {
        return if (packageFqName.isRoot) {
            relativeClassName.asString()
        } else {
            packageFqName.asString() + "." + relativeClassName.asString()
        }
    }

    private fun normalize(name: String): String {
        return if (name.indexOf('$') < 0 && name.indexOf('/') < 0) {
            name
        } else {
            name.replace('$', '.').replace('/', '.')
        }
    }

    // Things rarely clash, so all array lists are pre-sized with `1`.
    private fun <K, V> MutableMap<K, MutableList<V>>.addToBucket(key: K, value: V) {
        getOrPut(key) { ArrayList(1) }.add(value)
    }
}
