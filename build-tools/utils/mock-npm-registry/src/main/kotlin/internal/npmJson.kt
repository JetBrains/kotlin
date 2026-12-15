/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.testing.npm.internal

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** The `package.json` inside a package tarball. */
@Serializable
internal data class PackageJson(
    val name: String,
    val version: String,
    val dependencies: Map<String, String>,
)

/** The metadata of a package that [MockNpmRegistry] serves at `/<name>`, with all its versions. */
@Serializable
internal data class Packument(
    val name: String,
    /** Tags of versions by name. [MockNpmRegistry] sets only `latest`. */
    @SerialName("dist-tags")
    val distTags: Map<String, String>,
    /** In the JSON, an object keyed by [PackumentVersion.version], see [PackumentVersionsSerializer]. */
    @Serializable(with = PackumentVersionsSerializer::class)
    val versions: List<PackumentVersion>,
)

/**
 * Encodes [PackumentVersion]s as the `versions` object of a [Packument], keyed by [PackumentVersion.version],
 * so that a key always matches its version.
 * The versions are written in precedence order, so the JSON does not depend on the order the versions were published in.
 */
internal object PackumentVersionsSerializer : KSerializer<List<PackumentVersion>> {
    private val mapSerializer = MapSerializer(String.serializer(), PackumentVersion.serializer())

    override val descriptor: SerialDescriptor = mapSerializer.descriptor

    override fun serialize(encoder: Encoder, value: List<PackumentVersion>) {
        val versions = value.sortedWith(compareBy(semVerComparator) { it.version }).associateBy { it.version }
        require(versions.size == value.size) { "Duplicate versions: ${value.map { it.version }}" }
        encoder.encodeSerializableValue(mapSerializer, versions)
    }

    override fun deserialize(decoder: Decoder): List<PackumentVersion> =
        decoder.decodeSerializableValue(mapSerializer).map { (key, version) ->
            require(key == version.version) { "The key '$key' does not match the version '${version.version}'" }
            version
        }
}

/** One version in a [Packument]. */
@Serializable
internal data class PackumentVersion(
    val name: String,
    val version: String,
    val dependencies: Map<String, String>,
    val dist: Dist,
) {
    /** Where to download a [PackumentVersion], and how to verify the download. */
    @Serializable
    internal data class Dist(
        val tarball: String,
        /** The SHA-512 of the tarball in Subresource Integrity format, `sha512-<base64>`. */
        val integrity: String,
        /** The SHA-1 of the tarball in hex, which old npm versions check instead of [integrity]. */
        val shasum: String,
    )


}
