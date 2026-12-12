/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan

import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.CompilerConfigurationKey
import org.jetbrains.kotlin.config.nativeBinaryOptions.BinaryOptions
import org.jetbrains.kotlin.konan.config.NativeConfigurationKeys
import org.jetbrains.kotlin.konan.target.KonanTarget
import java.security.MessageDigest

private val cachePolicies: Map<CompilerConfigurationKey<*>, CachePolicy> =
        NativeConfigurationKeys.cachePolicies + BinaryOptions.all.associate { it.compilerConfigurationKey to it.cachePolicy }

private fun keysWithPolicy(predicate: (CachePolicy) -> Boolean): List<CompilerConfigurationKey<*>> =
        cachePolicies.filterValues(predicate).keys.sortedBy { it.toString() }

private val keysAffectingCaches = keysWithPolicy { it.affectsCacheFlavor }

private val keysOnlyPropagatedToCacheBuilds = keysWithPolicy { it == CachePolicy.PROPAGATED }

/** Returns a name of the first option which prevents using the caches, if any. */
internal fun CompilerConfiguration.findOptionIncompatibleWithCaches(): String? = cachePolicies.entries
        .filter { it.value == CachePolicy.INCOMPATIBLE }
        .map { it.key }
        .sortedBy { it.toString() }
        .firstOrNull { this[it] != null }?.toString()

/**
 * The options passed to the cache builds. The cache flavor is computed from the same values,
 * so a cache is always looked up by the values of the options it is built with.
 *
 * Every option affecting the caches according to its [CachePolicy] must be declared in [declarations] with its resulting and
 * default values (see [option]): the compiler might validate or adjust the specified value, and specifying a default (or an ignored)
 * value explicitly must not change the cache flavor, otherwise the caches shipped with the distribution wouldn't be reused.
 * The options which are only propagated to the cache builds are passed as is from [configuration].
 */
internal class CacheBuildOptions(
        private val configuration: CompilerConfiguration,
        // The cache flavor prefix: target, -g, -opt.
        target: KonanTarget,
        debug: Boolean,
        optimizationsEnabled: Boolean,
        declarations: CacheBuildOptions.() -> Unit
) {
    private class Option<T : Any>(
            val key: CompilerConfigurationKey<T>,
            val value: T?,
            val default: T?,
            val flavorValue: ((T) -> String)?,
    ) {
        fun setUp(cacheBuildConfiguration: CompilerConfiguration) = cacheBuildConfiguration.putIfNotNull(key, value)

        fun flavor(policies: Set<CachePolicy>): String? {
            if (flavorValue == null || cachePolicies[key] !in policies) return null
            if (value == null || value == default) return null
            return "-$key=${flavorValue(value)}"
        }
    }

    private val declaredOptions = mutableListOf<Option<*>>()
    private val declaredKeys = mutableSetOf<CompilerConfigurationKey<*>>()

    init {
        // The fixed cache flavor prefix:
        declare(Option(NativeConfigurationKeys.KONAN_TARGET, target.toString(), default = null, flavorValue = null))
        declare(Option(NativeConfigurationKeys.DEBUG, debug, default = null, flavorValue = null))
        declare(Option(NativeConfigurationKeys.OPTIMIZATION, optimizationsEnabled, default = null, flavorValue = null))

        declarations()
        val undeclaredKeys = keysAffectingCaches.filter { it !in declaredKeys }
        require(undeclaredKeys.isEmpty()) {
            "The options affecting the caches must be declared with their default values: ${undeclaredKeys.joinToString()}"
        }
    }

    private fun declare(option: Option<*>) {
        require(declaredKeys.add(option.key)) { "Option ${option.key} is declared twice" }
        declaredOptions += option
    }

    /** Declares an option affecting the caches. It is a part of a cache flavor when its [value] differs from the [default]. */
    fun <T : Any> option(key: CompilerConfigurationKey<T>, value: T?, default: T?, flavorValue: (T) -> String = ::renderFlavorValue) {
        require(cachePolicies[key]?.affectsCacheFlavor == true) {
            "Option $key doesn't affect the cache flavor according to its policy"
        }
        declare(Option(key, value, default, flavorValue))
    }

    fun setUp(cacheBuildConfiguration: CompilerConfiguration) {
        declaredOptions.forEach { it.setUp(cacheBuildConfiguration) }
        for (key in keysOnlyPropagatedToCacheBuilds) {
            configuration[key]?.let { cacheBuildConfiguration.put(key, it) }
        }
    }

    private val cacheFlavorPrefix = buildString {
        append(target.toString())
        if (debug) append("-g")
        if (optimizationsEnabled) append("-opt")
        append("STATIC")
    }

    /**
     * Returns the cache flavor accounting for the options with the [predicate].
     * Prepends [flavorName] with the fixed cache flavor prefix as well.
     */
    fun flavor(flavorName: String, predicate: (CachePolicy) -> Boolean): String {
        val policies = CachePolicy.entries.filter(predicate).toSet()
        return "$cacheFlavorPrefix-$flavorName" + declaredOptions.mapNotNull { it.flavor(policies) }.joinToString("")
    }
}

// Strings, lists, etc. might be long or contain characters not allowed in the file names, so use their hashes instead.
private fun renderFlavorValue(value: Any): String = when (value) {
    is Enum<*> -> value.name
    is Boolean, is Number, is UInt -> value.toString()
    else -> {
        MessageDigest.getInstance("SHA-256").digest(value.toString().toByteArray())
                .take(4).joinToString("") { "%02x".format(it) }
    }
}
