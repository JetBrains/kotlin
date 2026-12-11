/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package kotlin.metadata.test

import kotlin.metadata.jvm.KotlinClassMetadata
import org.jetbrains.kotlin.metadata.deserialization.MetadataVersion
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.metadata.jvm.JvmMetadataVersion
import kotlin.metadata.jvm.KotlinModuleMetadata
import kotlin.metadata.jvm.UnstableMetadataApi
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class DifferentVersionsTest {
    private val metadata = DifferentVersionsTest::class.java.getMetadata()

    fun Metadata.changeVersion(newVersion: IntArray) = Metadata(
        kind, newVersion,
        @Suppress("DEPRECATION") bytecodeVersion,
        data1, data2, extraString, packageName, extraInt,
    )

    fun Metadata.addFlag(flags: Int) = Metadata(
        kind, metadataVersion,
        @Suppress("DEPRECATION") bytecodeVersion,
        data1, data2, extraString, packageName, extraInt or flags,
    )

    @Test
    @Disabled("Enable when KT-83081 is fixed")
    fun readsCurrentVersion() {
        assertContentEquals(MetadataVersion.INSTANCE.toArray(), metadata.metadataVersion)
        assertIs<KotlinClassMetadata.Class>(KotlinClassMetadata.readStrict(metadata))
        assertIs<KotlinClassMetadata.Class>(KotlinClassMetadata.readLenient(metadata))
    }

    @Test
    fun readsNextVersion() {
        val md = metadata.changeVersion(MetadataVersion.INSTANCE_NEXT.toArray())
        assertIs<KotlinClassMetadata.Class>(KotlinClassMetadata.readStrict(md))
        assertIs<KotlinClassMetadata.Class>(KotlinClassMetadata.readLenient(md))
    }

    @Test
    fun readsN2Version() {
        val versionPlus2 = MetadataVersion.INSTANCE.next().next()
        val md = metadata.changeVersion(versionPlus2.toArray())
        assertFailsWith<IllegalArgumentException> { KotlinClassMetadata.readStrict(md) }
        assertIs<KotlinClassMetadata.Class>(KotlinClassMetadata.readLenient(md))
    }

    @Test
    fun readsArbitraryFutureVersion() {
        val md = metadata.changeVersion(intArrayOf(7, 5, 0))
        assertFailsWith<IllegalArgumentException> { KotlinClassMetadata.readStrict(md) }
        assertIs<KotlinClassMetadata.Class>(KotlinClassMetadata.readLenient(md))
    }

    @Test
    fun lenientCantReadPre1Version() { // strict is tested in MetadataExceptionsTest.testReadObsoleteVersion
        val md = metadata.changeVersion(intArrayOf(1, 0, 0))
        assertFailsWith<IllegalArgumentException> { KotlinClassMetadata.readLenient(md) }
    }

    @Test
    fun readsStrictSemanticsFlag() {
        val md = metadata.changeVersion(MetadataVersion.INSTANCE_NEXT.toArray()).addFlag(1 shl 3)
        assertFailsWith<IllegalArgumentException> { KotlinClassMetadata.readStrict(md) }
        assertIs<KotlinClassMetadata.Class>(KotlinClassMetadata.readLenient(md))
    }

    @Test // We decided to allow reading pre-release flag by both versions
    fun readsPreReleaseFlag() {
        val md = metadata.changeVersion(MetadataVersion.INSTANCE_NEXT.toArray()).addFlag(1 shl 1)
        assertIs<KotlinClassMetadata.Class>(KotlinClassMetadata.readStrict(md))
        assertIs<KotlinClassMetadata.Class>(KotlinClassMetadata.readLenient(md))
    }

    @OptIn(UnstableMetadataApi::class)
    @Test
    fun readModuleMetadataStrictSemanticsFlag() {
        val path = "META-INF/kotlin-stdlib.kotlin_module"
        val resource = DifferentVersionsTest::class.java.classLoader.getResource(path) ?: error("No resource found named '$path'.")
        val md = KotlinModuleMetadata.readStrict(resource.readBytes())
        val latestStableSupported = JvmMetadataVersion.LATEST_STABLE_SUPPORTED
        md.version = JvmMetadataVersion(latestStableSupported.major, latestStableSupported.minor + 2, latestStableSupported.patch)
        val futureVersion = md.writeImpl()

        assertFailsWith<IllegalArgumentException> { KotlinModuleMetadata.readStrict(futureVersion) }
        assertIs<KotlinModuleMetadata>(KotlinModuleMetadata.readLenient(futureVersion))
    }
}
