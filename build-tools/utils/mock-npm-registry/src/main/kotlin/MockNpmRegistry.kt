/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.testing.npm

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.cio.*
import io.ktor.server.engine.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.jetbrains.kotlin.gradle.testing.npm.internal.PackageJson
import org.jetbrains.kotlin.gradle.testing.npm.internal.Packument
import org.jetbrains.kotlin.gradle.testing.npm.internal.PackumentVersion
import org.jetbrains.kotlin.gradle.testing.npm.internal.semVerComparator
import java.io.ByteArrayOutputStream
import java.nio.file.attribute.FileTime
import java.security.MessageDigest
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.GZIPOutputStream

/**
 * A local npm registry for tests, so that `npm install` needs neither the network nor real packages.
 *
 * It serves only the packages [published][publish] to it, and responds 404 to anything else,
 * including unknown packages and the audit endpoint.
 * A version can be published while the registry is running,
 * for example to make a newer version of a package match an already locked version range.
 *
 * npm reads the registry with plain `GET` requests:
 * - `/<name>` (or `/@scope%2f<name>`) returns the package metadata, the "packument".
 * - `/<name>/-/<name>-<version>.tgz` returns a package tarball. The URL is the one listed in the packument.
 *
 * The tarballs are deterministic, so that the integrity recorded in a `package-lock.json` stays valid
 * for the lifetime of the registry.
 * A `package-lock.json` records the absolute tarball URLs, so it is only valid for the registry that created it.
 *
 * Point npm to the registry with `--registry=`[url].
 * npm does not fail on an invalid registry URL, but silently falls back to `registry.npmjs.org`,
 * so assert on the [requests] to check that npm really used this registry.
 *
 * To also catch requests to other hosts, make npm use the registry as its proxy too:
 * `--proxy=`[url], `--https-proxy=`[url] and `--noproxy=`[host].
 * The registry rejects every proxy request to another host with 403, so npm fails at once, and records it in [requests].
 * Yarn has no `--noproxy`, so it sends its requests to the registry through the proxy too, which the registry serves.
 */
class MockNpmRegistry private constructor() : AutoCloseable {

    /**
     * The published versions by package name, then by version.
     *
     * Concurrent maps, because tests publish from their own thread while the server reads from its threads.
     */
    private val packages = ConcurrentHashMap<String, ConcurrentHashMap<String, PublishedVersion>>()

    /** Thread-safe, because the server records requests from its threads while the test reads [requests]. */
    private val requestLog: CopyOnWriteArrayList<String> = CopyOnWriteArrayList()

    private val server: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration> =
        embeddedServer(CIO, host = HOST, port = 0) {
            routing {
                route("{...}") {
                    handle {
                        handle(call)
                    }
                }
            }
        }

    /** The host the registry listens on, for example to exclude it from a proxy. */
    val host: String get() = HOST

    /** The URL of the registry, ending with `/`. */
    val url: String

    init {
        server.start(wait = false)
        // TODO is there a way to avoid runBlocking, especially in an `init {}`? Using `by lazy {}` could help, but I want to avoid `runBlocking {}` at all...
        val port = runBlocking { server.engine.resolvedConnectors().single().port }
        url = "http://$HOST:$port/" // TODO is there a way to avoid IDE warning "HTTP links are not secure"?
    }

    /**
     * The decoded paths of the received requests, in the order they were received.
     *
     * A request to another host, sent to this registry as a proxy, is recorded as its target instead,
     * for example `registry.npmjs.org:443`, and has no leading `/`.
     */
    val requests: List<String>
        get() = requestLog.toList()

    /**
     * Publishes [version] of the package [name].
     *
     * The package contains only its `package.json`.
     * Publishing the same version again replaces it.
     */
    // TODO maybe 'mockPackage' would be a clearer name?
    fun publish(
        name: String,
        version: String,
        dependencies: Map<String, String> = emptyMap(),
    ) {
        val packageJson = json.encodeToString(PackageJson(name, version, dependencies))
        val tarball = tarGz(mapOf("package/package.json" to packageJson))
        packages.computeIfAbsent(name) {
            ConcurrentHashMap()
        }[version] = PublishedVersion(dependencies, tarball)
    }

    override fun close() {
        server.stop(gracePeriodMillis = 0, timeoutMillis = 1000)
    }

    private suspend fun handle(call: ApplicationCall) {
        // A proxy request targets another host: `CONNECT host:port` for https, or `GET http://host/path` for http.
        // Yarn also sends the requests to this registry through the proxy, as `GET <url>path`.
        val target = call.request.uri.removePrefix(url.removeSuffix("/"))
        if (!target.startsWith("/")) {
            requestLog.add(target)
            call.respondText("MockNpmRegistry does not proxy requests to other hosts", status = HttpStatusCode.Forbidden)
            return
        }

        val path = target.substringBefore('?').decodeURLPart()
        requestLog.add(path)

        if (call.request.httpMethod != HttpMethod.Get) {
            respondNotFound(call)
            return
        }

        val tarballSeparator = path.indexOf("/-/")
        if (tarballSeparator >= 0) {
            val name = path.substring(1, tarballSeparator)
            val fileName = path.substring(tarballSeparator + "/-/".length)
            val tarball =
                packages[name]?.entries?.firstOrNull { (version, _) -> tarballFileName(name, version) == fileName }?.value?.tarball
            if (tarball == null) {
                respondNotFound(call)
            } else {
                call.respondBytes(tarball, ContentType.Application.OctetStream)
            }
            return
        }

        val packument = createPakument(name = path.removePrefix("/"))
        if (packument == null) {
            respondNotFound(call)
        } else {
            // Prevent npm from reusing cached metadata after a new version is published.
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respondText(packument, ContentType.Application.Json)
        }
    }

    private suspend fun respondNotFound(call: ApplicationCall) {
        call.respondText("""{"error":"Not found"}""", ContentType.Application.Json, HttpStatusCode.NotFound)
    }

    private fun createPakument(name: String): String? {
        // A snapshot, so that `latest` is one of the listed versions even if a version is published meanwhile.
        val versions = packages[name]?.toMap() ?: return null
        val latest = versions.keys.maxWithOrNull(semVerComparator) ?: return null
        val packument = Packument(
            name = name,
            distTags = mapOf("latest" to latest),
            versions = versions.map { (version, published) ->
                PackumentVersion(
                    name = name,
                    version = version,
                    dependencies = published.dependencies,
                    dist = PackumentVersion.Dist(
                        tarball = "$url$name/-/${tarballFileName(name, version)}",
                        integrity = "sha512-" + Base64.getEncoder().encodeToString(published.tarball.digest("SHA-512")),
                        shasum = published.tarball.digest("SHA-1").toHexString(),
                    ),
                )
            },
        )
        return json.encodeToString(packument)
    }

    /** A version of a package: the dependencies its `package.json` declares, and its tarball. */
    private class PublishedVersion(
        val dependencies: Map<String, String>,
        val tarball: ByteArray,
    )

    companion object {
        /** Writes the packuments and `package.json` files pretty-printed, so they are easy to read when debugging a test. */
        private val json = Json { prettyPrint = true }

        /**
         * An IP literal instead of `localhost`, because Node.js may resolve `localhost` to `::1`,
         * where the registry does not listen.
         */
        private const val HOST = "127.0.0.1"

        /**
         * Starts a registry. [close] it to stop it.
         *
         * Every registry is independent, with its own port, packages and [requests].
         * Use one registry per test, as [UseMockNpmRegistry] does,
         * so that a test sees neither the packages nor the requests of another test.
         */
        fun start(): MockNpmRegistry = MockNpmRegistry()

        /** The file name npm uses for the tarball of a package, without the scope of the package. */
        private fun tarballFileName(name: String, version: String): String =
            "${name.substringAfterLast('/')}-$version.tgz"

        private fun ByteArray.digest(algorithm: String): ByteArray =
            MessageDigest.getInstance(algorithm).digest(this)

        /**
         * Creates a gzipped tar archive of [files], `path -> content`.
         *
         * All metadata is fixed, so the same files always produce the same bytes.
         */
        private fun tarGz(files: Map<String, String>): ByteArray {
            val archive = ByteArrayOutputStream()
            // The JDK writes 0 as the modification time in the gzip header, so the gzip bytes are deterministic too.
            TarArchiveOutputStream(GZIPOutputStream(archive)).use { tar ->
                tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                files.forEach { (path, content) ->
                    val data = content.toByteArray()
                    val entry = TarArchiveEntry(path).apply {
                        size = data.size.toLong()
                        // A new entry has the current time. The other metadata (mode 644, uid and gid 0) is already fixed.
                        setModTime(FileTime.fromMillis(0))
                    }
                    tar.putArchiveEntry(entry)
                    tar.write(data)
                    tar.closeArchiveEntry()
                }
            }
            return archive.toByteArray()
        }
    }
}
