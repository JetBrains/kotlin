/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.incremental.libraryDiff.klib.util

import org.jetbrains.kotlin.buildtools.api.jvm.ClassSnapshotGranularity.CLASS_LEVEL
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.incremental.classpathDiff.ClasspathEntrySnapshotter
import org.jetbrains.kotlin.incremental.libraryDiff.klib.KlibEntrySnapshot
import org.jetbrains.kotlin.incremental.libraryDiff.klib.KlibEntrySnapshotter
import org.jetbrains.kotlin.incremental.libraryDiff.klib.KlibFileSnapshot
import org.jetbrains.kotlin.library.components.metadata
import org.jetbrains.kotlin.library.loader.KlibLoader
import org.jetbrains.kotlin.library.metadata.KlibMetadataProtoBuf
import org.jetbrains.kotlin.library.metadata.parsePackageFragment
import org.jetbrains.kotlin.metadata.ProtoBuf
import org.jetbrains.kotlin.metadata.deserialization.NameResolverImpl
import org.jetbrains.kotlin.metadata.deserialization.getExtensionOrNull
import org.jetbrains.kotlin.name.FqName
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files

abstract class KlibSnapshotTestCommon {

    @field:TempDir
    lateinit var tmpDir: File

    private val sourceFilePaths = mutableMapOf<Any, String>()

    /** E.g. `com/example/Base.kt`, to identify snapshots in test expectations. Works for snapshots of klibs built by [snapshotKlib]. */
    val KlibFileSnapshot.sourceFilePath: String
        get() = sourceFilePaths.getValue(sourceFilePathKey)

    /**
     * The package content hash covers the fragment's name tables, which hold its source file name, so it identifies the fragment.
     * `removeDuplicateClasses` keeps the package snapshot of the fragments it trims, so the key also works for them.
     */
    private val KlibFileSnapshot.sourceFilePathKey: Any
        get() = packageName to packageSnapshot.contentHash

    val KlibFileSnapshot.contentHashes: List<Any>
        get() = listOf(packageSnapshot.contentHash) + classSnapshots.map { it.classId to it.contentHash }

    val klibTestDataDir: File
        get() = ForTestCompileRuntime.transformTestDataPath("compiler/incremental-compilation-impl/testData/org/jetbrains/kotlin/incremental/libraryDiff/klib")

    /** Compiles the Kotlin sources in [srcDir] to a klib and snapshots it. */
    fun snapshotKlib(srcDir: File): KlibEntrySnapshot {
        val klib = compileToKlib(srcDir, Files.createTempDirectory(tmpDir.toPath(), "klib").toFile())
        val snapshot = KlibEntrySnapshotter.snapshot(klib, settings)
        recordSourceFilePaths(klib, snapshot.klibFileSnapshots)
        return snapshot
    }

    private val settings =
        ClasspathEntrySnapshotter.Settings(CLASS_LEVEL, parseInlinedLocalClasses = false, expandTypeAliases = false)

    /** Reads the fragments of [klib] in the same order as `KlibFileSnapshotter`, so they line up with [snapshots]. */
    private fun recordSourceFilePaths(klib: File, snapshots: List<KlibFileSnapshot>) {
        val metadata = KlibLoader { libraryPaths(klib.path) }.load().librariesStdlibFirst.single().metadata
        val paths = metadata.getPackageNames().flatMap { packageName ->
            metadata.getPackageFragmentNames(packageName).map { fragmentName ->
                parsePackageFragment(metadata.getPackageFragment(packageName, fragmentName)).computeSourceFilePath(FqName(packageName))
            }
        }
        check(paths.size == snapshots.size) { "Expected ${snapshots.size} fragments in $klib, found ${paths.size}" }
        snapshots.forEachIndexed { index, snapshot ->
            val path = paths[index]
            val previousPath = sourceFilePaths.put(snapshot.sourceFilePathKey, path)
            check(previousPath == null || previousPath == path) { "Fragments $previousPath and $path have the same key" }
        }
    }

    // TODO(KT-91548): read it from the fragment itself once it is stored at the package fragment level.
    private fun ProtoBuf.PackageFragment.computeSourceFilePath(packageName: FqName): String {
        val nameResolver = NameResolverImpl(strings, qualifiedNames)
        val fileId = class_List.firstNotNullOfOrNull { it.getExtensionOrNull(KlibMetadataProtoBuf.classFile) }
            ?: `package`.functionList.firstNotNullOfOrNull { it.getExtensionOrNull(KlibMetadataProtoBuf.functionFile) }
            ?: `package`.propertyList.firstNotNullOfOrNull { it.getExtensionOrNull(KlibMetadataProtoBuf.propertyFile) }
            ?: `package`.typeAliasList.firstNotNullOfOrNull { it.getExtensionOrNull(KlibMetadataProtoBuf.typeAliasFile) }
        val sourceFile = fileId?.let { nameResolver.getString(it) } ?: "<package>"
        return if (packageName.isRoot) sourceFile else "${packageName.asString().replace('.', '/')}/$sourceFile"
    }
}
