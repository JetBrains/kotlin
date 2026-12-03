/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.target.generator

/**
 * The content of `kotlin-native-targets.yaml`: the Kotlin/Native targets and the hosts that build them.
 *
 * Targets and hosts keep the order of the file, so that generated tables keep it too.
 */
class NativeTargets(
    val targets: List<NativeTarget>,
    val hosts: List<NativeHost>,
) {
    private val targetsByName: Map<String, NativeTarget> = targets.associateBy { it.name }

    fun target(name: String): NativeTarget = targetsByName[name] ?: error("Unknown target '$name'")
}

class NativeTarget(
    /** The Kotlin/Native name, e.g. `macos_arm64`. */
    val name: String,
    /** The name of the `Family` entry, e.g. `OSX`. */
    val family: String,
    /** The name of the `Architecture` entry, e.g. `ARM64`. */
    val architecture: String,
    val tests: TestKind,
    val deprecation: DeprecationLevel?,
) {
    /** The name of the `KonanTarget` object, e.g. `MACOS_ARM64`. */
    val objectName: String get() = name.uppercase()
}

class NativeHost(
    /** The host target, e.g. `macos_arm64`. */
    val target: NativeTarget,
    /** The OS as `HostManager.hostOs()` names it, e.g. `osx`. */
    val os: String,
    /** The architecture as `HostManager.hostArch()` names it, e.g. `aarch64`. */
    val architecture: String,
    /** The targets the host can link binaries for, in the order of the file. Includes [target]. */
    val linkableTargets: List<NativeTarget>,
)

enum class TestKind { NONE, HOST, SIMULATOR }

enum class DeprecationLevel { WARNING, ERROR }
