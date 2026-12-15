/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.testing.npm

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.jetbrains.kotlin.gradle.testing.npm.internal.PackageJson
import org.jetbrains.kotlin.gradle.testing.npm.internal.Packument
import org.jetbrains.kotlin.gradle.testing.npm.internal.PackumentVersion
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.*
import java.util.zip.GZIPInputStream
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

@UseMockNpmRegistry
class MockNpmRegistryTest {

    @Test
    fun servesPackumentOfPublishedVersions(registry: MockNpmRegistry) {
        registry.publish("is-odd", "1.0.0")
        registry.publish("is-even", "1.0.0", dependencies = mapOf("is-odd" to "^1.0.0"))
        registry.publish("is-even", "1.1.0", dependencies = mapOf("is-odd" to "^1.0.0"))

        val response = registry.get("is-even")
        assertEquals(200, response.status)

        // The registry and this test share the `Packument` class, so check the JSON names npm reads separately.
        val json = Json.parseToJsonElement(response.body.decodeToString()).jsonObject
        assertEquals(setOf("name", "dist-tags", "versions"), json.keys)
        val versionJson = json.getValue("versions").jsonObject.getValue("1.0.0").jsonObject
        assertEquals(setOf("name", "version", "dependencies", "dist"), versionJson.keys)
        assertEquals(setOf("tarball", "integrity", "shasum"), versionJson.getValue("dist").jsonObject.keys)

        val packument = response.packument()
        assertEquals("is-even", packument.name)
        assertEquals(mapOf("latest" to "1.1.0"), packument.distTags)
        assertEquals(listOf("1.0.0", "1.1.0"), packument.versions.map { it.version })

        val version = packument.version("1.0.0")
        assertEquals("is-even", version.name)
        assertEquals("1.0.0", version.version)
        assertEquals(mapOf("is-odd" to "^1.0.0"), version.dependencies)
        assertEquals("${registry.url}is-even/-/is-even-1.0.0.tgz", version.dist.tarball)
    }

    @Test
    fun servesScopedPackageByEncodedName(registry: MockNpmRegistry) {
        registry.publish("@scope/pkg", "2.0.0")

        val packument = registry.get("@scope%2fpkg").packument()

        assertEquals("@scope/pkg", packument.name)
        val tarballUrl = packument.version("2.0.0").dist.tarball
        assertEquals("${registry.url}@scope/pkg/-/pkg-2.0.0.tgz", tarballUrl)
        assertEquals(200, getAbsolute(tarballUrl).status)
    }

    @Test
    fun tarballMatchesIntegrityAndShasum(registry: MockNpmRegistry) {
        registry.publish("is-odd", "1.0.0")

        val dist = registry.get("is-odd").packument().version("1.0.0").dist
        val tarball = getAbsolute(dist.tarball).body

        assertEquals("sha512-" + Base64.getEncoder().encodeToString(tarball.digest("SHA-512")), dist.integrity)
        assertEquals(tarball.digest("SHA-1").joinToString("") { "%02x".format(it) }, dist.shasum)
    }

    @Test
    fun tarballIsIdenticalOnRepeatedRequests(registry: MockNpmRegistry) {
        registry.publish("is-odd", "1.0.0")

        val first = registry.get("is-odd/-/is-odd-1.0.0.tgz").body
        val second = registry.get("is-odd/-/is-odd-1.0.0.tgz").body

        assertContentEquals(first, second)
    }

    @Test
    fun tarballMetadataIsFixed(registry: MockNpmRegistry) {
        registry.publish("is-odd", "1.0.0")

        val tgz = registry.get("is-odd/-/is-odd-1.0.0.tgz").body
        TarArchiveInputStream(GZIPInputStream(ByteArrayInputStream(tgz))).use { tar ->
            val entry = tar.nextEntry
            assertEquals(0L, entry.modTime.time)
            assertEquals(0L, entry.longUserId)
            assertEquals(0L, entry.longGroupId)
            assertEquals("644", (entry.mode and 0x1ff).toString(8))
        }
    }

    @Test
    fun tarballContainsPackageJson(registry: MockNpmRegistry) {
        registry.publish("is-even", "1.0.0", dependencies = mapOf("is-odd" to "^1.0.0"))

        val files = untar(registry.get("is-even/-/is-even-1.0.0.tgz").body)

        assertEquals(setOf("package/package.json"), files.keys)
        val packageJson = Json.decodeFromString<PackageJson>(files.getValue("package/package.json"))
        assertEquals("is-even", packageJson.name)
        assertEquals("1.0.0", packageJson.version)
        assertEquals(mapOf("is-odd" to "^1.0.0"), packageJson.dependencies)
    }

    @Test
    fun unknownPackageIsNotFound(registry: MockNpmRegistry) {
        assertEquals(404, registry.get("kotlin-shared-npm-project-unknown-package-kt-91655").status)
    }

    @Test
    fun unknownTarballVersionIsNotFound(registry: MockNpmRegistry) {
        registry.publish("is-odd", "1.0.0")

        assertEquals(404, registry.get("is-odd/-/is-odd-9.9.9.tgz").status)
    }

    @Test
    fun auditEndpointIsNotFound(registry: MockNpmRegistry) {
        assertEquals(404, registry.request("POST", "-/npm/v1/security/advisories/bulk").status)
    }

    @Test
    fun versionPublishedAfterStartIsServed(registry: MockNpmRegistry) {
        registry.publish("is-even", "1.0.0")
        assertEquals(listOf("1.0.0"), registry.get("is-even").packument().versions.map { it.version })

        registry.publish("is-even", "1.1.0")

        val packument = registry.get("is-even").packument()
        assertEquals(listOf("1.0.0", "1.1.0"), packument.versions.map { it.version })
        assertEquals("1.1.0", packument.distTags["latest"])
    }

    @Test
    fun latestIsTheHighestVersionByPrecedence(registry: MockNpmRegistry) {
        registry.publish("is-even", "1.10.0")
        registry.publish("is-even", "1.9.0")

        assertEquals("1.10.0", registry.get("is-even").packument().distTags["latest"])
    }

    @Test
    fun versionsAreKeyedByVersionInPrecedenceOrder(registry: MockNpmRegistry) {
        registry.publish("is-even", "1.10.0")
        registry.publish("is-even", "1.9.0")
        registry.publish("is-even", "1.0.0")

        val json = Json.parseToJsonElement(registry.get("is-even").body.decodeToString()).jsonObject
        val versionsJson = json.getValue("versions").jsonObject

        assertEquals(listOf("1.0.0", "1.9.0", "1.10.0"), versionsJson.keys.toList())
        versionsJson.forEach { (key, versionJson) ->
            assertEquals(key, versionJson.jsonObject.getValue("version").jsonPrimitive.content)
        }
    }

    @Test
    fun latestIgnoresPreReleaseAndBuildSuffixes(registry: MockNpmRegistry) {
        registry.publish("is-even", "1.2.4+build.1")
        registry.publish("is-even", "1.2.3-beta.10")

        assertEquals("1.2.4+build.1", registry.get("is-even").packument().distTags["latest"])
    }

    @Test
    fun requestsAreRecordedInOrder(registry: MockNpmRegistry) {
        registry.publish("is-odd", "1.0.0")

        registry.get("is-odd")
        registry.get("is-odd/-/is-odd-1.0.0.tgz")
        registry.get("unknown")

        assertEquals(listOf("/is-odd", "/is-odd/-/is-odd-1.0.0.tgz", "/unknown"), registry.requests)
    }

    @Test
    fun rejectsHttpsProxyTunnel(registry: MockNpmRegistry) {
        val statusLine = registry.sendRaw("CONNECT registry.npmjs.org:443 HTTP/1.1\r\nHost: registry.npmjs.org:443\r\n\r\n")

        assertEquals("HTTP/1.1 403 Forbidden", statusLine)
        assertEquals(listOf("registry.npmjs.org:443"), registry.requests)
    }

    @Test
    @Suppress("HttpUrlsUsage") // npm sends plain http requests to a proxy as absolute URLs.
    fun rejectsHttpProxyRequest(registry: MockNpmRegistry) {
        registry.publish("is-odd", "1.0.0")

        val statusLine = registry.sendRaw("GET http://registry.npmjs.org/is-odd HTTP/1.1\r\nHost: registry.npmjs.org\r\n\r\n")

        assertEquals("HTTP/1.1 403 Forbidden", statusLine)
        assertEquals(listOf("http://registry.npmjs.org/is-odd"), registry.requests)
    }

    @Test
    fun servesProxyRequestToItself(registry: MockNpmRegistry) {
        registry.publish("is-odd", "1.0.0")
        val authority = URI(registry.url).authority

        // Yarn sends all its requests through the proxy, including the ones to the registry.
        val statusLine = registry.sendRaw("GET ${registry.url}is-odd HTTP/1.1\r\nHost: $authority\r\nConnection: close\r\n\r\n")

        assertEquals("HTTP/1.1 200 OK", statusLine)
        assertEquals(listOf("/is-odd"), registry.requests)
    }

    companion object {
        /** Sends [request] as is, as a proxy client would, and returns the status line of the response. */
        private fun MockNpmRegistry.sendRaw(request: String): String {
            val port = URI(url).port
            return Socket(host, port).use { socket ->
                socket.soTimeout = 10_000
                socket.getOutputStream().apply {
                    write(request.toByteArray(Charsets.US_ASCII))
                    flush()
                }
                socket.getInputStream().bufferedReader(Charsets.US_ASCII).readLine()
            }
        }

        private class Response(val status: Int, val body: ByteArray) {
            fun packument(): Packument = Json.decodeFromString(body.decodeToString())
        }

        private fun Packument.version(version: String): PackumentVersion = versions.single { it.version == version }

        private fun MockNpmRegistry.get(path: String): Response = request("GET", path)

        private fun MockNpmRegistry.request(method: String, path: String): Response = getAbsolute(url + path, method)

        private fun getAbsolute(url: String, method: String = "GET"): Response {
            val connection = URL(url).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = method
                val status = connection.responseCode
                val stream = if (status < 400) connection.inputStream else connection.errorStream
                return Response(status, stream?.use { it.readBytes() } ?: ByteArray(0))
            } finally {
                connection.disconnect()
            }
        }

        private fun ByteArray.digest(algorithm: String): ByteArray = MessageDigest.getInstance(algorithm).digest(this)

        /** Reads the regular files of a gzipped tar archive, as `path -> content`. */
        private fun untar(tgz: ByteArray): Map<String, String> {
            val files = mutableMapOf<String, String>()
            TarArchiveInputStream(GZIPInputStream(ByteArrayInputStream(tgz))).use { tar ->
                while (true) {
                    val entry = tar.nextEntry ?: break
                    if (entry.isFile) {
                        files[entry.name] = tar.readBytes().decodeToString()
                    }
                }
            }
            return files
        }
    }
}
