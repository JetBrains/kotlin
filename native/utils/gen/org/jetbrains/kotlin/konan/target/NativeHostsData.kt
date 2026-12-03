// This file was generated automatically. See native/targets/generator/README.md
// DO NOT MODIFY IT MANUALLY.

package org.jetbrains.kotlin.konan.target

/**
 * The hosts that have a Kotlin/Native distribution, from `kotlin-native-targets.yaml`.
 */
internal object NativeHostsData {
    /**
     * The host target of each supported host, by its OS and architecture as `HostManager.hostOs()` and `HostManager.hostArch()` name them.
     */
    public fun hostTargets(): Map<Pair<String, String>, KonanTarget> = mapOf(
        Pair("linux", "x86_64") to KonanTarget.LINUX_X64,
        Pair("windows", "x86_64") to KonanTarget.MINGW_X64,
        Pair("osx", "aarch64") to KonanTarget.MACOS_ARM64,
    )

    /**
     * The targets each host can link binaries for, by the host target.
     */
    public fun linkableTargets(): Map<KonanTarget, Set<KonanTarget>> = mapOf(
        KonanTarget.LINUX_X64 to setOf(
            KonanTarget.LINUX_X64,
            KonanTarget.LINUX_ARM32_HFP,
            KonanTarget.LINUX_ARM64,
            KonanTarget.MINGW_X64,
            KonanTarget.ANDROID_X86,
            KonanTarget.ANDROID_X64,
            KonanTarget.ANDROID_ARM32,
            KonanTarget.ANDROID_ARM64,
        ),
        KonanTarget.MINGW_X64 to setOf(
            KonanTarget.LINUX_X64,
            KonanTarget.LINUX_ARM32_HFP,
            KonanTarget.LINUX_ARM64,
            KonanTarget.MINGW_X64,
            KonanTarget.ANDROID_X86,
            KonanTarget.ANDROID_X64,
            KonanTarget.ANDROID_ARM32,
            KonanTarget.ANDROID_ARM64,
        ),
        KonanTarget.MACOS_ARM64 to setOf(
            KonanTarget.LINUX_X64,
            KonanTarget.LINUX_ARM32_HFP,
            KonanTarget.LINUX_ARM64,
            KonanTarget.MINGW_X64,
            KonanTarget.ANDROID_X86,
            KonanTarget.ANDROID_X64,
            KonanTarget.ANDROID_ARM32,
            KonanTarget.ANDROID_ARM64,
            KonanTarget.MACOS_ARM64,
            KonanTarget.IOS_ARM64,
            KonanTarget.IOS_X64,
            KonanTarget.IOS_SIMULATOR_ARM64,
            KonanTarget.WATCHOS_ARM64,
            KonanTarget.WATCHOS_X64,
            KonanTarget.WATCHOS_SIMULATOR_ARM64,
            KonanTarget.WATCHOS_DEVICE_ARM64,
            KonanTarget.TVOS_ARM64,
            KonanTarget.TVOS_X64,
            KonanTarget.TVOS_SIMULATOR_ARM64,
        ),
    )
}
