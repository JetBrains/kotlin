/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.incremental.libraryDiff.klib

import org.jetbrains.kotlin.incremental.ClassProtoData
import org.jetbrains.kotlin.incremental.PackagePartProtoData
import org.jetbrains.kotlin.incremental.ProtoData
import org.jetbrains.kotlin.library.metadata.parsePackageFragment
import org.jetbrains.kotlin.metadata.deserialization.NameResolverImpl
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.serialization.deserialization.getClassId

class KlibEntrySnapshot(
    val klibFileSnapshots: List<KlibFileSnapshot>,
)

/**
 * A snapshot of one package fragment of a klib.
 *
 * [packageName] is not unique: a package may have several fragments, also across klibs.
 *
 * [classInfos] and [packageMemberNames] include only accessible classes and non-private package members.
 */
class KlibFileSnapshot(
    val packageName: FqName,
    val contentHash: Long,

    val classInfos: List<KlibClassInfo>,
    val packageMemberNames: Set<String>,

    val classMemberLevelSnapshot: KlibFileInfo?,
)

class KlibFileInfo(
    val packageName: FqName,
    val packageFragmentProto: ByteArray,
) {
    /** Like [KlibFileSnapshot.classInfos], includes only accessible classes. */
    val proto: List<ProtoData> by lazy {
        buildList {
            val fragment = parsePackageFragment(packageFragmentProto)
            val nameResolver = NameResolverImpl(fragment.strings, fragment.qualifiedNames)

            addAll(fragment.getAccessibleClasses(nameResolver).values.map { ClassProtoData(it, nameResolver) })
            add(PackagePartProtoData(fragment.`package`, nameResolver, packageName))
        }
    }
}

class KlibClassInfo(
    val classId: ClassId,
    val supertypes: List<ClassId>,
)

internal fun KlibFileInfo.getClassProtoData(classId: ClassId): ClassProtoData =
    proto.filterIsInstance<ClassProtoData>().single { (val proto1 = proto, val nameResolver) ->
        nameResolver.getClassId(proto1.fqName) == classId
    }

internal fun KlibFileInfo.getPackagePartProtoData() =
    proto.filterIsInstance<PackagePartProtoData>().single()

