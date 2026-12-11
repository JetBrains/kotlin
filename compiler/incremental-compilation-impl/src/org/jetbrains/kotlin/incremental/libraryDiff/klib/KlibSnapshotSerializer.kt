/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.incremental.libraryDiff.klib

import com.intellij.util.io.DataExternalizer
import org.jetbrains.kotlin.incremental.classpathDiff.ClassIdExternalizerWithInterning
import org.jetbrains.kotlin.incremental.classpathDiff.FqNameExternalizerWithInterning
import org.jetbrains.kotlin.incremental.storage.FqNameExternalizer
import org.jetbrains.kotlin.incremental.storage.ListExternalizer
import org.jetbrains.kotlin.incremental.storage.LongExternalizer
import org.jetbrains.kotlin.incremental.storage.SetExternalizer
import org.jetbrains.kotlin.incremental.storage.StringExternalizer
import java.io.DataInput
import java.io.DataOutput

object KlibEntrySnapshotExternalizer : DataExternalizer<KlibEntrySnapshot> {

    override fun save(output: DataOutput, snapshot: KlibEntrySnapshot) {
        ListExternalizer(KlibSnapshotExternalizer).save(output, snapshot.klibFileSnapshots)
    }

    override fun read(input: DataInput): KlibEntrySnapshot {
        return KlibEntrySnapshot(
            klibFileSnapshots = ListExternalizer(KlibSnapshotExternalizer).read(input),
        )
    }
}

internal object KlibSnapshotExternalizer : DataExternalizer<KlibFileSnapshot> {

    override fun save(output: DataOutput, snapshot: KlibFileSnapshot) {
        FqNameExternalizer.save(output, snapshot.packageName)
        ListExternalizer(KlibClassSnapshotExternalizer).save(output, snapshot.classSnapshots)
        KlibPackageSnapshotExternalizer.save(output, snapshot.packageSnapshot)
    }

    override fun read(input: DataInput): KlibFileSnapshot {
        return KlibFileSnapshot(
            // To reduce memory usage, apply object interning to the package name as it is commonly shared
            packageName = FqNameExternalizerWithInterning.read(input),
            classSnapshots = ListExternalizer(KlibClassSnapshotExternalizer).read(input),
            packageSnapshot = KlibPackageSnapshotExternalizer.read(input),
        )
    }
}

internal object KlibClassSnapshotExternalizer : DataExternalizer<KlibClassSnapshot> {

    override fun save(output: DataOutput, snapshot: KlibClassSnapshot) {
        ClassIdExternalizerWithInterning.save(output, snapshot.classId)
        LongExternalizer.save(output, snapshot.contentHash)
        ListExternalizer(ClassIdExternalizerWithInterning).save(output, snapshot.supertypes)
    }

    override fun read(input: DataInput): KlibClassSnapshot {
        return KlibClassSnapshot(
            // To reduce memory usage, apply object interning to package names of class ids as they are commonly shared
            classId = ClassIdExternalizerWithInterning.read(input),
            contentHash = LongExternalizer.read(input),
            supertypes = ListExternalizer(ClassIdExternalizerWithInterning).read(input),
        )
    }
}

internal object KlibPackageSnapshotExternalizer : DataExternalizer<KlibPackageSnapshot> {

    override fun save(output: DataOutput, snapshot: KlibPackageSnapshot) {
        FqNameExternalizer.save(output, snapshot.packageName)
        LongExternalizer.save(output, snapshot.contentHash)
        SetExternalizer(StringExternalizer).save(output, snapshot.packageMemberNames)
    }

    override fun read(input: DataInput): KlibPackageSnapshot {
        return KlibPackageSnapshot(
            // To reduce memory usage, apply object interning to the package name as it is commonly shared
            packageName = FqNameExternalizerWithInterning.read(input),
            contentHash = LongExternalizer.read(input),
            packageMemberNames = SetExternalizer(StringExternalizer).read(input),
        )
    }
}
