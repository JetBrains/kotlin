/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.config.keys.generator

import org.jetbrains.kotlin.backend.konan.CachePolicy
import org.jetbrains.kotlin.config.keys.generator.model.DeprecatedKey
import org.jetbrains.kotlin.config.keys.generator.model.Key
import org.jetbrains.kotlin.config.keys.generator.model.KeysContainer
import org.jetbrains.kotlin.utils.SmartPrinter
import org.jetbrains.kotlin.utils.withIndent
import kotlin.properties.PropertyDelegateProvider
import kotlin.properties.ReadOnlyProperty
import kotlin.reflect.KType
import kotlin.reflect.full.starProjectedType

/**
 * The keys of the Kotlin/Native compiler. Each key declares its [CachePolicy],
 * and the generated object gets the `cachePolicies` map.
 */
abstract class NativeKeysContainer(packageName: String, className: String) : KeysContainer(packageName, className) {
    @PublishedApi
    internal val cachePolicies = mutableMapOf<String, CachePolicy>()

    inline fun <reified T : Any> key(
        comment: String? = null,
        defaultValue: String? = null,
        lazyDefaultValue: String? = null,
        importsToAdd: List<String> = emptyList(),
        accessorName: String? = null,
        throwOnNull: Boolean = true,
        optIns: List<Annotation> = emptyList(),
        annotations: List<Annotation> = emptyList(),
        cachePolicy: CachePolicy,
    ): PropertyDelegateProvider<Any?, ReadOnlyProperty<Any?, Key>> = PropertyDelegateProvider { thisRef, property ->
        cachePolicies[property.name] = cachePolicy
        key<T>(
            comment,
            defaultValue,
            lazyDefaultValue,
            importsToAdd,
            accessorName,
            throwOnNull,
            optIns,
            annotations,
        ).provideDelegate(thisRef, property)
    }

    override val additionalImportableTypes: List<KType>
        get() = listOf(CachePolicy::class.starProjectedType)

    override fun SmartPrinter.generateAdditionalMembers() {
        // Skip the deprecated keys: each such key is an alias of its replacement key, and it's the replacement key
        // that has a proper cache policy, not the deprecated one.
        val regularKeys = keys.filter { it !is DeprecatedKey }
        val withoutPolicy = regularKeys.filter { it.name !in cachePolicies }
        require(withoutPolicy.isEmpty()) { "Specify the cache policy for ${withoutPolicy.map { it.name }} in $className" }

        println("// How the options interact with the compiler caches.")
        println("@JvmField")
        println("val cachePolicies: Map<CompilerConfigurationKey<*>, CachePolicy> = mapOf(")
        withIndent {
            for (key in regularKeys) {
                println("${key.name} to CachePolicy.${cachePolicies.getValue(key.name).name},")
            }
        }
        println(")")
    }
}
