/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(ExperimentalWasmDsl::class)

package org.jetbrains.kotlin.gradle.unitTests

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.gradle.api.Project
import org.gradle.api.internal.project.ProjectInternal
import org.gradle.testfixtures.ProjectBuilder
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.KotlinBrowserBundler
import org.jetbrains.kotlin.gradle.targets.js.ir.DevServerWorkAction
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinWasmDevServerTaskImpl
import org.jetbrains.kotlin.gradle.targets.js.npm.tasks.KotlinImportMapGenerateTask
import org.jetbrains.kotlin.gradle.util.assertLogContains
import org.jetbrains.kotlin.gradle.util.assertLogDoesNotContain
import org.jetbrains.kotlin.gradle.util.buildProject
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.util.kotlin
import org.jetbrains.kotlin.gradle.util.withGradleLogCapture
import org.jetbrains.kotlin.gradle.utils.getFile
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.InetSocketAddress
import java.net.ProxySelector
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/**
 * The development server serves produced artifacts, npm dependencies, and Kotlin sources from the project root.
 *
 * The project root directory is served only to make source maps work in a browser,
 * so only Kotlin sources must be available from it - any other file there may contain secrets.
 *
 * Requests of other sites are refused by the `Host` header check, which prevents DNS rebinding.
 *
 * The npm root package directory is mounted under a URL prefix.
 * This prefix must be exactly the URL path a browser requests for an npm dependency,
 * and that path is defined by the development import map of [KotlinImportMapGenerateTask].
 * The tests of a configured project generate a real import map and resolve its paths with [DevServerWorkAction],
 * so the two sides can't diverge unnoticed.
 */
class DevServerWorkActionTest {

    @Test
    fun `serves the content directory and Kotlin sources of the project root`(
        @TempDir
        tempDir: File,
    ) {
        val project = project(tempDir)

        val responses = project.withDevServer { client ->
            listOf(
                "/",
                "/index.html",
                "/main.wasm",
                "/src/wasmJsMain/kotlin/A.kt",
                "/build/wasm/node_modules/foo/dist/foo.mjs",
                "/build/wasm/node_modules/foo/package.json",
                "/build/wasm/packages/app/node_modules/bar/index.mjs",
                "/build/dist/../../src/wasmJsMain/kotlin/A.kt",
            ).associateWith { client.get(it) }
        }

        assertEquals(
            responses.keys.associateWith { 200 },
            responses.mapValues { (_, response) -> response.status },
        )

        assertEquals(INDEX_HTML, responses.getValue("/").body)
        assertEquals(INDEX_HTML, responses.getValue("/index.html").body)

        val servedSource = responses.getValue("/src/wasmJsMain/kotlin/A.kt")
        assertEquals(MAIN_SOURCE, servedSource.body)
        assertEquals("text/kotlin; charset=utf-8", servedSource.contentType)

        val servedNpmModule = responses.getValue("/build/wasm/node_modules/foo/dist/foo.mjs")
        assertEquals(NPM_MODULE, servedNpmModule.body)
        assertEquals("application/javascript", servedNpmModule.contentType)
        assertEquals(NPM_PACKAGE_JSON, responses.getValue("/build/wasm/node_modules/foo/package.json").body)
        assertEquals(NPM_MODULE, responses.getValue("/build/wasm/packages/app/node_modules/bar/index.mjs").body)
    }

    @Test
    fun `refuses files of the project root which are not Kotlin sources`(
        @TempDir
        tempDir: File,
    ) {
        val project = project(tempDir)

        val responses = project.withDevServer { client ->
            listOf(
                "/local.properties",
                "/.env",
                "/src/wasmJsMain/resources/index.html",
                "/src/wasmJsMain/kotlin",
                "/../outside.kt",
                "/%2e%2e/outside.kt",
                "/build/dist/../../../outside.kt",
                "/build/wasmFoo/secret.js",
                "/build/wasm",
                "/build/wasm/package.json",
                "/build/wasm/.npmrc",
                "/build/wasm/packages/other/kotlin/other.mjs",
                "/build/wasm/packages/app/package.json",
                "/build/wasm/node_modules/../../../local.properties",
                "//" + project.rootDir.resolve("local.properties").invariantSeparatorsPath.trimStart('/'),
            ).associateWith { client.get(it) }
        }

        assertEquals(
            responses.keys.associateWith { 404 },
            responses.mapValues { (_, response) -> response.status },
        )
    }

    @Test
    fun `refuses a path which is not a valid file path`(
        @TempDir
        tempDir: File,
    ) {
        val project = project(tempDir)

        // such a path can't be requested over HTTP, but it must not break the resolution either
        assertNull(
            DevServerWorkAction.resolveFile(
                "src/wasmJsMain/kotlin/A\u0000.kt",
                project.servedDirectories(),
            )
        )
    }

    @Test
    fun `refuses a URL prefix which a browser can't request`(
        @TempDir
        tempDir: File,
    ) {
        val project = project(tempDir)

        assertFailsWith<IllegalArgumentException> {
            DevServerWorkAction.servedDirectories(
                project.contentDir,
                project.npmRootPackageDir,
                "../out/wasm",
                project.rootDir,
            )
        }
    }

    @Test
    fun `refuses requests with a Host header of another site`(
        @TempDir
        tempDir: File,
    ) {
        val project = project(tempDir)

        val responses = project.withDevServer { client ->
            val port = client.port
            mapOf(
                // the server host, with and without the port
                "localhost:$port" to 200,
                "localhost" to 200,
                // IP literals can't be rebound through DNS
                "127.0.0.1:$port" to 200,
                "[::1]:$port" to 200,
                // another site tries to read the project sources after DNS rebinding
                "evil.example" to 403,
                "evil.example:$port" to 403,
            ).mapValues { (hostHeader, expectedStatus) ->
                expectedStatus to client.get("/", hostHeader)
            }
        }

        assertEquals(
            responses.mapValues { (_, response) -> response.first },
            responses.mapValues { (_, response) -> response.second.status },
        )

        assertEquals("403 Forbidden: Host 'evil.example' is not allowed", responses.getValue("evil.example").second.body)
    }

    @Test
    fun `allows only local host names and IP literals in a Host header`() {
        assertHostsAllowed(
            serverHost = SERVER_HOST,
            "localhost" to true,
            "localhost:8080" to true,
            "LOCALHOST:8080" to true,
            "127.0.0.1" to true,
            "127.0.0.1:8080" to true,
            "192.168.1.10:8080" to true,
            "[::1]" to true,
            "[::1]:8080" to true,
            "[fe80::1]:8080" to true,
            // requests without a usable header can't be sent with HttpClient,
            // which always sets it to the authority of the request URI
            null to false,
            "" to false,
            " " to false,
            ":8080" to false,
            "evil.example" to false,
            "evil.example:8080" to false,
            "localhost.evil.example" to false,
            "127.0.0.1.evil.example" to false,
            // a malformed port
            "localhost:" to false,
            "localhost:abc" to false,
            "localhost:80:80" to false,
            "[::1]:abc" to false,
            // not IPv4 literals
            "1.2.3" to false,
            "1.2.3.256" to false,
            "1.2.3.4.5" to false,
            // an IPv6 literal must be enclosed in brackets, and only it can be
            "::1" to false,
            "[::1" to false,
            "[::1]junk" to false,
            "[localhost]" to false,
            "[127.0.0.1]" to false,
        )
    }

    @Test
    fun `allows the configured server host in a Host header`() {
        assertHostsAllowed(
            serverHost = "my.dev.box",
            "my.dev.box" to true,
            "my.dev.box:8080" to true,
            "MY.DEV.BOX:8080" to true,
            "localhost:8080" to true,
            "other.dev.box:8080" to false,
        )

        // a server bound to all interfaces is still available only by an IP address or `localhost`
        assertHostsAllowed(
            serverHost = "0.0.0.0",
            "0.0.0.0:8080" to true,
            "192.168.1.10:8080" to true,
            "localhost:8080" to true,
            "my-laptop.local:8080" to false,
        )
    }

    @Test
    fun `warns when the server is bound to a non-loopback address`(
        @TempDir
        tempDir: File,
    ) {
        val project = project(tempDir)

        val nonLoopbackLogs = withGradleLogCapture {
            project.withDevServer(host = "0.0.0.0") {}
        }
        nonLoopbackLogs.assertLogContains(NON_LOOPBACK_WARNING)

        val loopbackLogs = withGradleLogCapture {
            project.withDevServer {}
        }
        loopbackLogs.assertLogDoesNotContain(NON_LOOPBACK_WARNING)
    }

    @Test
    fun `npm root package directory is mounted under its root relative path`() {
        val project = wasmProject()

        assertEquals("build/wasm", project.devServerTask().npmRootPackagePrefix.get())
    }

    @Test
    fun `npm dependencies are served under the import map paths`() {
        assertNpmDependencyIsServed(wasmProject())
    }

    @Test
    fun `npm dependencies are served under the import map paths in a subproject`() {
        val rootProject = buildProject(projectBuilder = { withName("root-project") })

        assertNpmDependencyIsServed(
            wasmProject(projectBuilder = { withParent(rootProject).withName("app") })
        )
    }

    @Test
    fun `npm dependencies are served under the import map paths when the build directory is outside the project`() {
        assertNpmDependencyIsServed(
            wasmProject(
                preApplyCode = {
                    layout.buildDirectory.set(projectDir.parentFile.resolve("out/${project.name}"))
                }
            )
        )
    }

    @Test
    fun `npm dependencies are served under the import map paths in a subproject with the build directory outside the project`() {
        val rootProject = buildProject(projectBuilder = { withName("root-project") })

        assertNpmDependencyIsServed(
            wasmProject(
                projectBuilder = { withParent(rootProject).withName("app") },
                preApplyCode = {
                    rootProject.layout.buildDirectory.set(rootProject.projectDir.parentFile.resolve("out/root-project"))
                    layout.buildDirectory.set(projectDir.parentFile.resolve("out/${project.name}"))
                }
            )
        )
    }

    /**
     * Asserts that [DevServerWorkAction.isHostAllowed] of a server started on [serverHost]
     * allows exactly those `Host` headers of [expectations] which are mapped to `true`.
     */
    private fun assertHostsAllowed(serverHost: String, vararg expectations: Pair<String?, Boolean>) {
        val expected = expectations.toMap()

        assertEquals(
            expected,
            expected.mapValues { (hostHeader, _) -> DevServerWorkAction.isHostAllowed(hostHeader, serverHost) },
            "Allowed Host headers of the development server started on '$serverHost'",
        )
    }

    /**
     * Asserts that the development server of [project] serves an npm dependency
     * at the path its development import map points to.
     */
    private fun assertNpmDependencyIsServed(project: ProjectInternal) {
        val devServer = project.devServerTask()
        val npmRootPackageDirectory = devServer.npmRootPackageDirectory.getFile()
        val npmModuleFile = installNpmPackage(npmRootPackageDirectory)
        val npmRootPackagePrefix = devServer.npmRootPackagePrefix.get()

        val importMapPath = project.generateImportMap().getValue(NPM_PACKAGE_NAME)

        val servedFile = DevServerWorkAction.resolveFile(
            requestPathOf(importMapPath),
            DevServerWorkAction.servedDirectories(
                project.contentDirectory(),
                npmRootPackageDirectory,
                npmRootPackagePrefix,
                project.rootDir,
            ),
        )

        assertEquals(
            npmModuleFile.normalize().absoluteFile,
            servedFile?.normalize()?.absoluteFile,
            "The import map refers to the npm dependency as '$importMapPath', " +
                    "so the development server must serve it at '${requestPathOf(importMapPath)}', " +
                    "but the npm root package directory is mounted at '$npmRootPackagePrefix'",
        )
    }

    private fun wasmProject(
        projectBuilder: ProjectBuilder.() -> Unit = {},
        preApplyCode: Project.() -> Unit = {},
    ): ProjectInternal = buildProjectWithMPP(projectBuilder, preApplyCode) {
        kotlin {
            wasmJs {
                binaries.executable()
                browser(KotlinBrowserBundler.NONE)
            }
        }
    }.also { it.evaluate() }

    private fun Project.devServerTask(): KotlinWasmDevServerTaskImpl =
        tasks.withType(KotlinWasmDevServerTaskImpl::class.java).single()

    /**
     * Returns the directory the link task syncs the application into.
     *
     * It is not taken from [KotlinWasmDevServerTaskImpl.contentDirectory],
     * because the output of a task can't be queried before the task has run.
     */
    private fun Project.contentDirectory(): File =
        layout.buildDirectory.dir("compileSync/wasmJs/main/developmentExecutable/kotlin").get().asFile

    /**
     * Creates an npm package as if it had been installed by a package manager.
     *
     * Returns the file the package resolves to.
     */
    private fun installNpmPackage(npmRootPackageDirectory: File): File {
        val packageDirectory = npmRootPackageDirectory.resolve("node_modules/$NPM_PACKAGE_NAME")
        val moduleFile = packageDirectory.resolve(NPM_PACKAGE_MAIN)
        moduleFile.parentFile.mkdirs()
        moduleFile.writeText(NPM_MODULE)
        packageDirectory.resolve("package.json")
            .writeText("""{ "name": "$NPM_PACKAGE_NAME", "main": "$NPM_PACKAGE_MAIN" }""")

        return moduleFile
    }

    /**
     * Runs the development import map task and returns the generated module name to module path mapping.
     */
    private fun Project.generateImportMap(): Map<String, String> {
        val importMapTask = tasks.withType(KotlinImportMapGenerateTask::class.java)
            .single { it.name.endsWith(DEV_IMPORT_MAP_TASK_SUFFIX) }
        importMapTask.importMapFile.getFile().parentFile.mkdirs()
        importMapTask.generate()

        val importMap = Json.parseToJsonElement(importMapTask.importMapFile.getFile().readText()).jsonObject
        return importMap.getValue("imports").jsonObject
            .mapValues { (_, modulePath) -> modulePath.jsonPrimitive.content }
    }

    /**
     * Returns the path of the request a browser sends for the import map entry [modulePath].
     *
     * Import map entries are resolved as URLs against the page, so dot segments are removed,
     * and `..` segments of an absolute path can't escape the root of the server.
     */
    private fun requestPathOf(modulePath: String): String {
        val segments = ArrayDeque<String>()
        modulePath.split('/').forEach { segment ->
            when (segment) {
                "", "." -> Unit
                ".." -> segments.removeLastOrNull()
                else -> segments.addLast(segment)
            }
        }

        return segments.joinToString("/")
    }

    private class DevServerProject(
        val contentDir: File,
        val npmRootPackageDir: File,
        val npmRootPackagePrefix: String,
        val rootDir: File,
    ) {
        fun servedDirectories() = DevServerWorkAction.servedDirectories(
            contentDir,
            npmRootPackageDir,
            npmRootPackagePrefix,
            rootDir,
        )
    }

    /**
     * Creates the directories of a project in [tempDir] as if it had been built,
     * without configuring a Gradle project.
     */
    private fun project(tempDir: File): DevServerProject {
        val rootDir = tempDir.resolve("project")

        val contentDir = rootDir.resolve("build/dist")
        contentDir.mkdirs()
        contentDir.resolve("index.html").writeText(INDEX_HTML)
        contentDir.resolve("main.wasm").writeText("wasm binary")

        val npmRootPackageDir = rootDir.resolve("build/wasm")
        npmRootPackageDir.resolve("node_modules/foo/dist").mkdirs()
        npmRootPackageDir.resolve("node_modules/foo/dist/foo.mjs").writeText(NPM_MODULE)
        npmRootPackageDir.resolve("node_modules/foo/package.json").writeText(NPM_PACKAGE_JSON)
        // files of the npm root package directory outside of `node_modules` are not dependencies
        npmRootPackageDir.resolve("package.json").writeText(NPM_PACKAGE_JSON)
        npmRootPackageDir.resolve(".npmrc").writeText("//registry.npmjs.org/:_authToken=hunter2")
        npmRootPackageDir.resolve("packages/other/kotlin").mkdirs()
        npmRootPackageDir.resolve("packages/other/kotlin/other.mjs").writeText(NPM_MODULE)
        // a workspace with a dependency which is not hoisted to the root `node_modules`
        npmRootPackageDir.resolve("packages/app/node_modules/bar").mkdirs()
        npmRootPackageDir.resolve("packages/app/node_modules/bar/index.mjs").writeText(NPM_MODULE)
        npmRootPackageDir.resolve("packages/app/package.json").writeText(NPM_PACKAGE_JSON)
        rootDir.resolve("build/wasmFoo").mkdirs()
        rootDir.resolve("build/wasmFoo/secret.js").writeText("not mounted")

        rootDir.resolve("src/wasmJsMain/kotlin").mkdirs()
        rootDir.resolve("src/wasmJsMain/kotlin/A.kt").writeText(MAIN_SOURCE)
        rootDir.resolve("src/wasmJsMain/resources").mkdirs()
        rootDir.resolve("src/wasmJsMain/resources/index.html").writeText(INDEX_HTML)

        rootDir.resolve("local.properties").writeText("password=hunter2")
        rootDir.resolve(".env").writeText("TOKEN=hunter2")

        // a Kotlin source outside of the project root, only the containment check can refuse it
        tempDir.resolve("outside.kt").writeText("fun outside() {}")

        return DevServerProject(contentDir, npmRootPackageDir, "build/wasm", rootDir)
    }

    private fun <T> DevServerProject.withDevServer(
        host: String = SERVER_HOST,
        action: (client: DevServerClient) -> T,
    ): T {
        val server = DevServerWorkAction.startServer(
            contentDir,
            npmRootPackageDir,
            npmRootPackagePrefix,
            rootDir,
            host,
            0,
        )
        return try {
            action(DevServerClient(server.address.port))
        } finally {
            server.stop(0)
            // The test directory is deleted automatically.
            // However, sometimes it does this too quickly.
            // So, give some time to allow the Server to close successfully, avoiding the error
            Thread.sleep(1000)
        }
    }

    private class DevServerResponse(val status: Int, val contentType: String?, val body: String)

    /**
     * Sends requests to the development server listening on [port].
     *
     * The [HttpClient] is bound to [port] through its proxy, so it is created once per server
     * and shared by all requests to it.
     */
    private class DevServerClient(val port: Int) {
        private val httpClient = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .proxy(ProxySelector.of(InetSocketAddress(SERVER_HOST, port)))
            .build()

        /**
         * Sends a GET request for [rawPath] with [hostHeader] as the `Host` header.
         *
         * [HttpClient] forbids setting this header and always derives it from the authority of the request URI,
         * so the server itself is used as an HTTP proxy:
         * the request is sent to [port], while its URI only provides [hostHeader] and [rawPath].
         *
         * [HttpClient] doesn't normalize the request [URI], so `..` segments reach the server exactly as written.
         * Don't use [URI.resolve] here, as it normalizes `..` segments.
         */
        fun get(rawPath: String, hostHeader: String = "$SERVER_HOST:$port"): DevServerResponse {
            val request = HttpRequest.newBuilder(URI("http://$hostHeader$rawPath")).GET().build()
            val response = httpClient.send(request, HttpResponse.BodyHandlers.ofString())

            return DevServerResponse(
                status = response.statusCode(),
                contentType = response.headers().firstValue("Content-Type").orElse(null),
                body = response.body(),
            )
        }
    }

    private companion object {
        const val INDEX_HTML = "<html><body>Hello, world</body></html>"
        const val MAIN_SOURCE = "fun main() {\n    println(\"Hello, world\")\n}"
        const val NPM_MODULE = "export const value = 42;"
        const val NPM_PACKAGE_JSON = "{\"type\":\"module\"}"

        const val NPM_PACKAGE_NAME = "foo"
        const val NPM_PACKAGE_MAIN = "dist/foo.mjs"

        /**
         * Distinguishes the import map of the development server from the one of the production distribution.
         */
        const val DEV_IMPORT_MAP_TASK_SUFFIX = "Server"

        const val SERVER_HOST = "localhost"

        const val NON_LOOPBACK_WARNING = "Development server is bound to non-loopback address"
    }
}
