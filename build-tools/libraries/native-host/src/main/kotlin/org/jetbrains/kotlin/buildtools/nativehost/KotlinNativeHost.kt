/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.nativehost

import java.io.Serializable
import java.util.Locale

/**
 * The OS and CPU architecture of a machine that runs builds.
 *
 * Can describe any host, including those without a Kotlin/Native distribution, such as Linux ARM64.
 * [KotlinNativeTargetSupport] tells what Kotlin/Native supports on a host.
 *
 * Hosts with the same [os] and [architecture] are equal, even if their [name] differs.
 */
public sealed interface KotlinNativeHost : Serializable {

    /** The operating system of the host. */
    public val os: KotlinNativeHostOs

    /** The CPU architecture of the host. */
    public val architecture: KotlinNativeHostArchitecture

    /**
     * `<os>-<architecture>`, e.g. `macos-aarch64`. If the host has a Kotlin/Native distribution, this is the
     * classifier of `kotlin-native-prebuilt`.
     *
     * An `UNKNOWN` OS or architecture is named by its `os.name` or `os.arch` value in lower case, with runs of
     * characters other than `a-z`, `0-9` and `_` replaced by `_`. Without such a value, it is `unknown`.
     * Don't parse the name.
     */
    public val name: String

    /** Factories of [KotlinNativeHost]. */
    public companion object {
        /**
         * The host of the running JVM, detected from `os.name` and `os.arch`. Unrecognized values give `UNKNOWN`.
         *
         * An x64 JVM on an Apple Silicon Mac gives [KotlinNativeHostArchitecture.X64].
         */
        @JvmStatic
        public fun current(): KotlinNativeHost = detect(System.getProperty("os.name"), System.getProperty("os.arch"))

        // Lets tests detect a host without changing system properties.
        internal fun detect(osName: String?, osArch: String?): KotlinNativeHost = DefaultKotlinNativeHost(
            os = KotlinNativeHostOs.detect(osName.orEmpty()),
            architecture = KotlinNativeHostArchitecture.detect(osArch.orEmpty()),
            rawOsName = osName.orEmpty(),
            rawOsArch = osArch.orEmpty(),
        )

        /** A host with the given [os] and [architecture], e.g. for tests. */
        @JvmStatic
        public fun of(os: KotlinNativeHostOs, architecture: KotlinNativeHostArchitecture): KotlinNativeHost =
            DefaultKotlinNativeHost(os, architecture, rawOsName = "", rawOsArch = "")
    }
}

/**
 * The operating system of a host.
 *
 * New entries can be added, so keep an `else` branch in `when`.
 */
public enum class KotlinNativeHostOs {
    /** `os.name` is `Mac OS X`. */
    MACOS,

    /** `os.name` is `Linux`. */
    LINUX,

    /** `os.name` starts with `Windows`. */
    WINDOWS,

    /** `os.name` is `FreeBSD`. */
    FREEBSD,

    /** Any other OS. */
    UNKNOWN;

    internal companion object {
        internal fun detect(osName: String): KotlinNativeHostOs = when {
            osName == "Mac OS X" -> MACOS
            osName == "Linux" -> LINUX
            osName.startsWith("Windows") -> WINDOWS
            osName == "FreeBSD" -> FREEBSD
            else -> UNKNOWN
        }
    }
}

/**
 * The CPU architecture of a host.
 *
 * New entries can be added, so keep an `else` branch in `when`.
 */
public enum class KotlinNativeHostArchitecture {
    /** `os.arch` is `x86`, `i386`, `i486`, `i586` or `i686`. */
    X86,

    /** `os.arch` is `x86_64` or `amd64`. */
    X64,

    /** `os.arch` is `arm`. */
    ARM32,

    /** `os.arch` is `aarch64` or `arm64`. */
    ARM64,

    /** `os.arch` is `riscv64`. */
    RISCV64,

    /** Any other architecture. */
    UNKNOWN;

    internal companion object {
        internal fun detect(osArch: String): KotlinNativeHostArchitecture = when (osArch) {
            "x86", "i386", "i486", "i586", "i686" -> X86
            "x86_64", "amd64" -> X64
            "arm" -> ARM32
            "arm64", "aarch64" -> ARM64
            "riscv64" -> RISCV64
            else -> UNKNOWN
        }
    }
}

private class DefaultKotlinNativeHost(
    override val os: KotlinNativeHostOs,
    override val architecture: KotlinNativeHostArchitecture,
    rawOsName: String,
    rawOsArch: String,
) : KotlinNativeHost {

    // The raw value replaces only the unknown part, e.g. `linux-ppc64le`.
    override val name: String = listOf(
        os.namePart ?: rawOsName.toNamePart(),
        architecture.namePart ?: rawOsArch.toNamePart(),
    ).joinToString("-")

    override fun equals(other: Any?): Boolean =
        other is DefaultKotlinNativeHost && os == other.os && architecture == other.architecture

    // Enum hash codes differ between JVM runs, ordinals don't.
    override fun hashCode(): Int = 31 * os.ordinal + architecture.ordinal

    override fun toString(): String = "KotlinNativeHost($name)"

    // Raw values can be empty or contain characters like `/` (`z/OS`).
    private fun String.toNamePart(): String =
        lowercase(Locale.ROOT).replace(unsafeNameCharacters, "_").ifEmpty { "unknown" }

    // Names of supported hosts must match the classifiers of kotlin-native-prebuilt.
    private val KotlinNativeHostOs.namePart: String?
        get() = when (this) {
            KotlinNativeHostOs.MACOS -> "macos"
            KotlinNativeHostOs.LINUX -> "linux"
            KotlinNativeHostOs.WINDOWS -> "windows"
            KotlinNativeHostOs.FREEBSD -> "freebsd"
            KotlinNativeHostOs.UNKNOWN -> null
        }

    private val KotlinNativeHostArchitecture.namePart: String?
        get() = when (this) {
            KotlinNativeHostArchitecture.X86 -> "x86"
            KotlinNativeHostArchitecture.X64 -> "x86_64"
            KotlinNativeHostArchitecture.ARM32 -> "arm"
            KotlinNativeHostArchitecture.ARM64 -> "aarch64"
            KotlinNativeHostArchitecture.RISCV64 -> "riscv64"
            KotlinNativeHostArchitecture.UNKNOWN -> null
        }

    companion object {
        @Suppress("unused") // read by Java serialization
        private const val serialVersionUID = 1L

        private val unsafeNameCharacters = Regex("[^a-z0-9_]+")
    }
}
