/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.target

import org.jetbrains.kotlin.io.readProperties
import java.io.File
import java.net.URLClassLoader
import java.security.MessageDigest
import java.util.Properties

/** A Kotlin/Native SDK built by `:kotlin-native:assembleCustomSdk`. It adds its [target] to a Kotlin/Native distribution. */
class NativeCustomSdk private constructor(val root: File, private val manifest: Properties) {
    val id: String = required("id")

    /** An SDK built from a clean Kotlin revision works with every compiler of this revision. Any other SDK is tied to one compiler. */
    private val isLocal = required("mode") == "local"

    val description: TargetDescription by lazy {
        TargetDescription(
            name = id,
            family = manifest.getProperty("family"),
            properties = manifest.stringPropertyNames().filter { it.startsWith("konan.") }
                .associate { it.removePrefix("konan.") to manifest.getProperty(it) },
            root = root,
            klibTarget = "$PORTABLE_TARGET.$id.${required("abiVersion")}" +
                    if (isLocal) ".local.${required("compilerFingerprint")}" else "",
        )
    }

    val target: KonanTarget get() = description.target
    val targetTriple: TargetTriple get() = description.targetTriple

    val platformLibraries: File get() = root.resolve("platformLibs")
    val includeDirectory: File get() = root.resolve("files/include")
    val libraryDirectory: File get() = root.resolve("files/lib")

    // SDKs with the same library ABI may still have different runtime bitcode or compiler extensions.
    // Both affect generated machine code. Keep the cache key independent of the installation directory.
    val cacheFingerprint: String by lazy {
        val digest = MessageDigest.getInstance("SHA-256")
        for (entry in listOf("manifest.properties", "runtime", "compiler-extension.jar", "platformLibs")) {
            val files = root.resolve(entry).walkTopDown().filter { it.isFile }.sortedBy { it.invariantSeparatorsPath }
            for (file in files) {
                digest.update(file.relativeTo(root).invariantSeparatorsPath.toByteArray())
                digest.update(0)
                digest.update(file.length().toString().toByteArray())
                digest.update(0)
                digest.update(file.readBytes())
            }
        }
        digest.digest().take(16).joinToString("") { "%02x".format(it) }
    }

    /** The compiler can load more classes of the extension at any time, so its class loader stays open. */
    fun createExtension(): NativeSdkExtension? {
        val name = manifest.getProperty("compilerExtension") ?: return null
        val jar = root.resolve("compiler-extension.jar")
        val loader = URLClassLoader(arrayOf(jar.toURI().toURL()), NativeSdkExtension::class.java.classLoader)
        return loader.loadClass(name).getConstructor().newInstance() as NativeSdkExtension
    }

    private fun required(key: String): String =
        requireNotNull(manifest.getProperty(key)) { "Missing '$key' in the manifest of the Kotlin/Native SDK '$root'." }

    private fun checkCompatibility(konanHome: File) {
        val host = manifest.getProperty("host")
        require(host == null || host == HostManager.hostName) { "SDK '$id' requires host '$host'. Current host is '${HostManager.hostName}'." }
        if (isLocal) {
            val compiler = konanHome.resolve("konan/compiler.fingerprint")
            require(compiler.isFile && compiler.readText().trim() == required("compilerFingerprint")) {
                "Local SDK '$id' requires the Kotlin/Native compiler that built it. Rebuild the SDK with the current compiler."
            }
        } else {
            val marker = konanHome.resolve("konan/compiler.revision")
            val compiler = if (marker.isFile) marker.toPath().readProperties() else Properties()
            val revision = required("revision")
            require(compiler.getProperty("clean") == "true" && compiler.getProperty("revision") == revision) {
                "SDK '$id' requires a Kotlin/Native distribution built from revision '$revision' without modifications."
            }
        }
    }

    companion object {
        const val PORTABLE_TARGET = "custom_sdk"

        /** Increase it together with the one in `AssembleCustomSdk` after an incompatible change of the files or the manifest of an SDK. */
        const val FORMAT_VERSION = "1"

        /** The target of libraries without any platform-specific code. They work with every SDK. */
        val portableTarget: KonanTarget =
            KonanTarget(PORTABLE_TARGET, Family("UNKNOWN", BinaryFormat.ELF), Architecture("UNKNOWN", 64))

        /** Gradle selects variants before it installs a compiler, so it can't check their compatibility. */
        fun read(path: String): NativeCustomSdk {
            val root = File(path).absoluteFile.normalize()
            val manifest = root.resolve("manifest.properties")
            require(manifest.isFile) { "Missing Kotlin/Native SDK manifest '$manifest'." }
            val properties = manifest.toPath().readProperties()
            // The Gradle plugin can be older or newer than the SDK. Check this first, because any other key can change.
            val format = properties.getProperty("formatVersion")
            require(format == FORMAT_VERSION) {
                "The Kotlin/Native SDK '$root' has the format version '$format'. This version of Kotlin supports '$FORMAT_VERSION'. " +
                        "Use the Kotlin version that the SDK was built for."
            }
            return NativeCustomSdk(root, properties)
        }

        fun load(path: String, konanHome: File): NativeCustomSdk = read(path).apply {
            checkCompatibility(konanHome)
            // Report an invalid description of a compatible SDK here as well.
            description
        }
    }
}
