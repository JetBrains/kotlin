/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.code

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.TestFactory
import java.nio.file.Path
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.UUID
import java.util.stream.Stream
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.readText
import kotlin.streams.asStream
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Checks the SPDX SBOMs published next to each artifact.
 *
 * The SBOMs list the whole dependency graph, which changes with most dependency updates.
 * So instead of comparing them to expected copies, the tests check properties that every SBOM must have.
 */
class SbomTest {
    @TestFactory
    fun everyArtifactHasSbom(): Stream<DynamicTest> {
        val artifactsWithSbom = findPublishedSboms().map { it.artifact }.toSet()

        return findExpectedArtifacts(".pom")
            .map { "${it.parent.fileName}" }
            // Gradle plugin markers only point to the plugin artifact, which has its own SBOM
            .filter { !it.endsWith(".gradle.plugin") }
            .map { artifact ->
                dynamicTest(artifact) {
                    if (artifact in artifactsWithoutSbom) {
                        assertTrue(
                            artifact !in artifactsWithSbom,
                            "An SBOM is published for $artifact, remove it from artifactsWithoutSbom",
                        )
                    } else {
                        assertTrue(artifact in artifactsWithSbom, "No SBOM is published for $artifact")
                    }
                }
            }.asStream()
    }

    @TestFactory
    fun documentInfoIsSet(): Stream<DynamicTest> = forEachSbom { sbom, document ->
        assertEquals("SPDX-2.3", document.string("spdxVersion"), "spdxVersion in $sbom")
        assertEquals(DOCUMENT_ID, document.string("SPDXID"), "SPDXID in $sbom")
        assertEquals("CC0-1.0", document.string("dataLicense"), "dataLicense in $sbom")
        assertTrue(!document.string("name").isNullOrBlank(), "No name in $sbom")

        val creators = document["creationInfo"]?.jsonObject?.strings("creators").orEmpty()
        assertTrue(CREATOR in creators, "'$CREATOR' is not among the creators $creators in $sbom")
    }

    @TestFactory
    fun creationTimesAreUtcTimestamps(): Stream<DynamicTest> = forEachSbom { sbom, document ->
        val created = document["creationInfo"]?.jsonObject?.string("created")
        try {
            Instant.parse(created.orEmpty())
        } catch (e: DateTimeParseException) {
            fail("SBOM creation time '$created' in $sbom is not an ISO-8601 UTC timestamp", e)
        }
    }

    @TestFactory
    fun documentNamespacesAreUuids(): Stream<DynamicTest> = forEachSbom { sbom, document ->
        val namespace = document.string("documentNamespace").orEmpty()
        assertTrue(namespace.startsWith(NAMESPACE_PREFIX), "Unexpected SBOM namespace '$namespace' in $sbom")
        try {
            UUID.fromString(namespace.removePrefix(NAMESPACE_PREFIX))
        } catch (e: IllegalArgumentException) {
            fail("SBOM namespace '$namespace' in $sbom does not end with a UUID", e)
        }
    }

    @TestFactory
    fun packagesHaveRequiredFields(): Stream<DynamicTest> = forEachSbom { sbom, document ->
        val packages = document.objects("packages")
        for (pkg in packages) {
            for (field in requiredPackageFields) {
                assertTrue(!pkg.string(field).isNullOrBlank(), "Package ${pkg.string("SPDXID")} has no $field in $sbom")
            }
        }

        val duplicateIds = packages.groupingBy { it.string("SPDXID") }.eachCount().filterValues { it > 1 }.keys
        assertTrue(duplicateIds.isEmpty(), "Duplicate package IDs $duplicateIds in $sbom")
    }

    @TestFactory
    fun documentDescribesOnePackage(): Stream<DynamicTest> = forEachSbom { sbom, document ->
        val describedIds = document.objects("relationships")
            .filter { it.string("spdxElementId") == DOCUMENT_ID && it.string("relationshipType") == "DESCRIBES" }
            .map { it.string("relatedSpdxElement") }

        if (sbom.artifact in sbomsWithoutPackages) {
            assertTrue(document.objects("packages").isEmpty(), "$sbom has packages, remove ${sbom.artifact} from sbomsWithoutPackages")
        } else {
            assertEquals(1, describedIds.size, "The document should describe exactly one package in $sbom")
        }
    }

    @TestFactory
    fun relationshipsReferToKnownElements(): Stream<DynamicTest> = forEachSbom { sbom, document ->
        val knownIds = document.objects("packages").map { it.string("SPDXID") }.toSet() + DOCUMENT_ID
        for (relationship in document.objects("relationships")) {
            for (field in listOf("spdxElementId", "relatedSpdxElement")) {
                val id = relationship.string(field)
                assertTrue(id in knownIds, "Relationship refers to unknown element '$id' in $sbom")
            }
        }
    }

    @TestFactory
    fun licenseReferencesAreDefined(): Stream<DynamicTest> = forEachSbom { sbom, document ->
        val definedLicenses = document.objects("hasExtractedLicensingInfos").map { it.string("licenseId") }.toSet()
        for (pkg in document.objects("packages")) {
            for (field in listOf("licenseDeclared", "licenseConcluded")) {
                for (reference in licenseRefRegex.findAll(pkg.string(field).orEmpty())) {
                    assertTrue(
                        reference.value in definedLicenses,
                        "Package ${pkg.string("SPDXID")} refers to undefined license '${reference.value}' in $sbom",
                    )
                }
            }
        }
    }

    companion object {
        private const val SBOM_EXTENSION = "spdx.json"
        private const val DOCUMENT_ID = "SPDXRef-DOCUMENT"
        private const val CREATOR = "Organization: JetBrains s.r.o."
        private const val NAMESPACE_PREFIX = "https://www.jetbrains.com/spdxdocs/"

        private val licenseRefRegex = Regex("""LicenseRef-[A-Za-z0-9.\-]+""")

        private val requiredPackageFields = listOf(
            "SPDXID",
            "name",
            "versionInfo",
            "supplier",
            "downloadLocation",
            "licenseDeclared",
        )

        /**
         * Artifacts that are published with a POM but without an SBOM.
         */
        private val artifactsWithoutSbom = setOf(
            // Built with Maven, and the SPDX plugin only runs in the Gradle build
            "kotlin-archetype-jvm",
            "kotlin-archetypes-parent",
            "kotlin-maven-allopen",
            "kotlin-maven-dataframe",
            "kotlin-maven-lombok",
            "kotlin-maven-noarg",
            "kotlin-maven-plugin",
            "kotlin-maven-power-assert",
            "kotlin-maven-sam-with-receiver",
            "kotlin-maven-serialization",
            "kotlin-osgi-bundle",
            "kotlin-project",

            // BOMs and metadata without dependencies of their own
            "kotlin-bom",
            "kotlin-dist-for-jps-meta",
            "kotlin-gradle-plugins-bom",

            // Built with Gradle, but no SBOM is configured for them
            "kotlin-js-plain-objects",
            "kotlinx-atomicfu-runtime",
        )

        /**
         * Artifacts whose SBOM lists no packages, not even the artifact itself.
         */
        private val sbomsWithoutPackages = setOf(
            "kotlin-dom-api-compat",
            "kotlin-parcelize-runtime-android",
        )

        private data class PublishedSbom(val artifact: String, val path: Path) {
            override fun toString(): String = "$path"
        }

        /**
         * The latest SBOM of each published artifact.
         * A local repository can hold several timestamped SNAPSHOT publications of the same artifact.
         */
        private fun findPublishedSboms(): Sequence<PublishedSbom> =
            findActualArtifacts(".$SBOM_EXTENSION", mustContainKotlinVersion = true)
                .map { PublishedSbom(artifact = "${it.parent.parent.fileName}", path = it) }
                .filter { it.artifact !in excludedProjects && it.artifact !in nativeBundles }
                .groupBy { it.path.parent }
                .values
                .map { sboms -> sboms.maxBy { it.path.getLastModifiedTime() } }
                .asSequence()

        private fun forEachSbom(check: (PublishedSbom, JsonObject) -> Unit): Stream<DynamicTest> =
            findPublishedSboms().map { sbom ->
                dynamicTest(sbom.artifact) {
                    check(sbom, Json.parseToJsonElement(sbom.path.readText()).jsonObject)
                }
            }.asStream()

        private fun JsonObject.string(key: String): String? =
            (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

        private fun JsonObject.strings(key: String): List<String> =
            (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }.orEmpty()

        private fun JsonObject.objects(key: String): List<JsonObject> =
            (this[key] as? JsonArray)?.map { it.jsonObject }.orEmpty()
    }
}
