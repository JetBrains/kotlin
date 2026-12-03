// This file was generated automatically. See native/targets/generator/README.md
// DO NOT MODIFY IT MANUALLY.

package org.jetbrains.kotlin.konan.target

import java.io.Serializable
import org.jetbrains.kotlin.konan.util.Named

private const val DEPRECATION_LINK: String = "https://kotl.in/native-targets-tiers"

public const val DEPRECATED_TARGET_MESSAGE: String =
        "Target will be removed in a future release. See: $DEPRECATION_LINK"

public const val DEPRECATED_TARGET_AS_ERROR_MESSAGE: String =
        "Compilation for this target is no longer supported. See: $DEPRECATION_LINK"

@Suppress("ClassName")
public sealed class KonanTarget(
    override val name: String,
    public val family: Family,
    public val architecture: Architecture,
) : Named,
    Serializable {
    override fun toString(): String = name

    override fun equals(other: Any?): Boolean = when {
        this === other -> true
        other !is KonanTarget -> false
        else -> this.name == other.name && this.family == other.family && this.architecture == other.architecture
    }

    override fun hashCode(): Int {
        var result = name.hashCode()
        result = 31 * result + family.hashCode()
        result = 31 * result + architecture.hashCode()
        return result
    }

    public object ANDROID_X64 : KonanTarget("android_x64", Family.ANDROID, Architecture.X64)

    public object ANDROID_X86 : KonanTarget("android_x86", Family.ANDROID, Architecture.X86)

    public object ANDROID_ARM32 : KonanTarget("android_arm32", Family.ANDROID, Architecture.ARM32)

    public object ANDROID_ARM64 : KonanTarget("android_arm64", Family.ANDROID, Architecture.ARM64)

    public object IOS_ARM64 : KonanTarget("ios_arm64", Family.IOS, Architecture.ARM64)

    public object IOS_X64 : KonanTarget("ios_x64", Family.IOS, Architecture.X64)

    public object IOS_SIMULATOR_ARM64 : KonanTarget("ios_simulator_arm64", Family.IOS, Architecture.ARM64)

    public object WATCHOS_ARM64 : KonanTarget("watchos_arm64", Family.WATCHOS, Architecture.ARM64)

    public object WATCHOS_X64 : KonanTarget("watchos_x64", Family.WATCHOS, Architecture.X64)

    public object WATCHOS_ARM32 : KonanTarget("watchos_arm32", Family.WATCHOS, Architecture.ARM32)

    public object WATCHOS_SIMULATOR_ARM64 : KonanTarget("watchos_simulator_arm64", Family.WATCHOS, Architecture.ARM64)

    public object WATCHOS_DEVICE_ARM64 : KonanTarget("watchos_device_arm64", Family.WATCHOS, Architecture.ARM64)

    public object TVOS_ARM64 : KonanTarget("tvos_arm64", Family.TVOS, Architecture.ARM64)

    public object TVOS_X64 : KonanTarget("tvos_x64", Family.TVOS, Architecture.X64)

    public object TVOS_SIMULATOR_ARM64 : KonanTarget("tvos_simulator_arm64", Family.TVOS, Architecture.ARM64)

    public object LINUX_X64 : KonanTarget("linux_x64", Family.LINUX, Architecture.X64)

    public object MINGW_X64 : KonanTarget("mingw_x64", Family.MINGW, Architecture.X64)

    public object MACOS_X64 : KonanTarget("macos_x64", Family.OSX, Architecture.X64)

    public object MACOS_ARM64 : KonanTarget("macos_arm64", Family.OSX, Architecture.ARM64)

    public object LINUX_ARM64 : KonanTarget("linux_arm64", Family.LINUX, Architecture.ARM64)

    public object LINUX_ARM32_HFP : KonanTarget("linux_arm32_hfp", Family.LINUX, Architecture.ARM32)

    public companion object {
        /**
         * All targets, by name.
         */
        public val predefinedTargets: Map<String, KonanTarget> by lazy {
            listOf(
                ANDROID_X64,
                ANDROID_X86,
                ANDROID_ARM32,
                ANDROID_ARM64,
                IOS_ARM64,
                IOS_X64,
                IOS_SIMULATOR_ARM64,
                WATCHOS_ARM64,
                WATCHOS_X64,
                WATCHOS_ARM32,
                WATCHOS_SIMULATOR_ARM64,
                WATCHOS_DEVICE_ARM64,
                TVOS_ARM64,
                TVOS_X64,
                TVOS_SIMULATOR_ARM64,
                LINUX_X64,
                MINGW_X64,
                MACOS_X64,
                MACOS_ARM64,
                LINUX_ARM64,
                LINUX_ARM32_HFP,
            ).associateBy { it.name }
        }

        /**
         * The targets that are deprecated with any level.
         *
         * Made lazy to break a class initialization cycle. See KT-82886
         */
        public val deprecatedTargets: Set<KonanTarget> by lazy {
            setOf(
                ANDROID_X64,
                ANDROID_X86,
                ANDROID_ARM32,
                ANDROID_ARM64,
                WATCHOS_X64,
                WATCHOS_ARM32,
                TVOS_X64,
                MACOS_X64,
                LINUX_ARM32_HFP,
            )
        }

        /**
         * The deprecated targets that are still usable: they are deprecated with a warning.
         */
        public val toleratedDeprecatedTargets: Set<KonanTarget> by lazy {
            setOf(
                ANDROID_X64,
                ANDROID_X86,
                ANDROID_ARM32,
                ANDROID_ARM64,
                LINUX_ARM32_HFP,
            )
        }
    }
}
