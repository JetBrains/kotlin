/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.target

import java.io.Serializable

/**
 * Classical way to describe a target platform.
 * Despite it's name, may contain more or less than 3 components.
 *
 * Example: arm64-apple-ios-simulator.
 * - arm64 - target hardware.
 * - apple - vendor.
 * - ios - operating system.
 * - simulator - environment.
 *
 * @see <a href="https://clang.llvm.org/docs/CrossCompilation.html#target-triple">Clang documentation for target triple</a>.
 */
data class TargetTriple(
        val architecture: String,
        val vendor: String,
        val os: String,
        val environment: String?
) : Serializable {
    companion object {
        /**
         * Parse <arch>-<vendor>-<os>-<environment?> [tripleString].
         *
         * This also accepts common triples without a vendor or an OS, for example 'aarch64-linux-ohos' and
         * 'riscv32-unknown-elf', and other names of Windows, for example 'x86_64-w64-mingw32'.
         */
        fun fromString(tripleString: String): TargetTriple {
            val components = tripleString.split('-').toMutableList()
            if (components.getOrNull(1).isOS() && !components.getOrNull(2).isOS()) components.add(1, "unknown")
            val os = components.getOrNull(2).orEmpty()
            when {
                components.size == 3 && os in setOf("elf", "eabi", "eabihf") -> components.add(2, "none")
                os.startsWith("mingw") -> {
                    components[2] = "windows"
                    if (components.size == 3) components.add("gnu")
                }
                os == "win32" -> components[2] = "windows"
            }
            // TODO: There might be other cases (e.g. of size 5),
            //  but let's support only these for now.
            require(components.size == 3 || components.size == 4) {
                "Malformed target triple: $tripleString. Expected format: <arch>-<vendor>-<os>-<environment?>."
            }
            return TargetTriple(
                    architecture = components[0],
                    vendor = components[1],
                    os = components[2],
                    environment = components.getOrNull(3)
            )
        }

        private fun String?.isOS(): Boolean = this != null &&
                matches(Regex("(linux|windows|win32|mingw.*|none|(freebsd|netbsd|openbsd|fuchsia)[0-9.]*)"))
    }

    override fun toString(): String {
        val envSuffix = environment?.let { "-$environment" }
                ?: ""
        return "$architecture-$vendor-$os$envSuffix"
    }
}

/**
 * Check that given target is Apple simulator.
 */
val TargetTriple.isSimulator: Boolean
    get() = environment == "simulator"

/**
 * Check that the given target is Mac Catalyst.
 */
val TargetTriple.isMacabi: Boolean
    get() = environment == "macabi"

/**
 * Appends version to OS part of triple.
 *
 * Useful for precise target specification in Clang and Swift.
 */
fun TargetTriple.withOSVersion(osVersion: String): TargetTriple =
        copy(os = "${os}${osVersion}")
