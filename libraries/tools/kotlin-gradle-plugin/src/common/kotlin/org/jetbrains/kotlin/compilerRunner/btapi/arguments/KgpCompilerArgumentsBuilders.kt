/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.compilerRunner.btapi.arguments

import org.jetbrains.kotlin.buildtools.api.DelicateBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.arguments.*
import java.io.Serializable

private const val DEPRECATED_CONTAINS = "Use isSet() instead"

/**
 * KGP implementations of the Build Tools API compiler arguments builders.
 *
 * They are used to configure a compilation when the BTA implementation is not loaded yet (e.g. at Gradle configuration time)
 * and are serializable to be passed into Gradle workers, where they are applied to the BTA implementation builders via [applyTo].
 *
 * @property level the most specific argument level of these arguments; keys of its [BtaArgumentLevel.hierarchy] are accepted
 */
internal abstract class KgpCommonToolArgumentsBuilder(
    val level: BtaArgumentLevel,
) : CommonToolArguments.Builder, Serializable {
    private val values = LinkedHashMap<BtaArgumentId, BtaArgumentValue>()
    private val recordedCommandLineArguments = ArrayList<String>()

    internal val typedValues: Map<BtaArgumentId, BtaArgumentValue> get() = values

    /**
     * Arguments passed to [applyCommandLineArguments], concatenated in the order of calls.
     */
    internal val commandLineArguments: List<String> get() = recordedCommandLineArguments

    /**
     * Replaces all the arguments recorded by [applyCommandLineArguments] with [arguments].
     */
    internal fun replaceCommandLineArguments(arguments: List<String>) {
        recordedCommandLineArguments.clear()
        recordedCommandLineArguments += arguments
    }

    private fun argumentId(key: Any): BtaArgumentId {
        val keyLevel = BtaArgumentLevel.of(key)
        require(keyLevel in level.hierarchy) {
            "Compiler argument ${keyLevel.idOfArgumentKey(key)} of level $keyLevel cannot be used in $level arguments"
        }
        return keyLevel.idOfArgumentKey(key)
    }

    protected fun setArgument(key: Any, value: Any?) {
        values[argumentId(key)] = BtaArgumentValue.encode(value)
    }

    @Suppress("UNCHECKED_CAST")
    protected fun <V> getArgument(key: Any): V {
        val id = argumentId(key)
        val value = values[id] ?: error("Compiler argument $id is not set")
        return value.decode() as V
    }

    /**
     * Check whether the value for the argument [key] was set.
     *
     * Replaces the deprecated `contains`. Build Tools API implementation builders have default values for all arguments,
     * so this check is only meaningful for KGP builders.
     */
    fun isSet(key: Any): Boolean = argumentId(key) in values

    override fun <V> get(key: CommonToolArguments.CommonToolArgument<V>): V = getArgument(key)
    override fun <V> set(key: CommonToolArguments.CommonToolArgument<V>, value: V) = setArgument(key, value)

    /** Returns the value of [key] if it was set, otherwise [defaultValue]. */
    fun <V> getOrDefault(key: CommonToolArguments.CommonToolArgument<V>, defaultValue: V): V =
        if (isSet(key)) getArgument(key) else defaultValue

    @Deprecated(DEPRECATED_CONTAINS, ReplaceWith("isSet(key)"), level = DeprecationLevel.ERROR)
    override fun contains(key: CommonToolArguments.CommonToolArgument<*>): Boolean = isSet(key)

    /**
     * Not supported: building immutable arguments requires the Build Tools API implementation.
     *
     * Use [applyTo] to apply these arguments to the BTA implementation builder instead.
     */
    override fun build(): Nothing = throw UnsupportedOperationException(
        "Building immutable compiler arguments is only supported by the Build Tools API implementation"
    )

    /**
     * Not supported: parsing command-line arguments requires the Build Tools API implementation.
     */
    @Deprecated(
        "This method is deprecated. Use applyCommandLineArguments instead.",
        ReplaceWith("applyCommandLineArguments(arguments)"),
    )
    override fun applyArgumentStrings(arguments: List<String>): Nothing = throw UnsupportedOperationException(
        "Resetting arguments and parsing command-line compiler arguments is only supported by the Build Tools API implementation"
    )

    /**
     * Records the command-line [arguments] without parsing them: parsing requires the Build Tools API implementation.
     *
     * Unlike in the Build Tools API implementation builders, arguments of consecutive calls are concatenated
     * and applied by [applyTo] at once, so repeated array arguments accumulate as on the compiler command line.
     */
    @DelicateBuildToolsApi
    override fun applyCommandLineArguments(arguments: List<String>) {
        recordedCommandLineArguments += arguments
    }

    override fun equals(other: Any?): Boolean =
        other is KgpCommonToolArgumentsBuilder &&
                other.javaClass == javaClass &&
                other.level == level &&
                other.values == values &&
                other.recordedCommandLineArguments == recordedCommandLineArguments

    override fun hashCode(): Int =
        31 * (31 * (31 * javaClass.hashCode() + level.hashCode()) + values.hashCode()) + recordedCommandLineArguments.hashCode()

    override fun toString(): String =
        "${javaClass.simpleName}($level, $values, $recordedCommandLineArguments)"
}

internal abstract class KgpCommonCompilerArgumentsBuilder(
    level: BtaArgumentLevel,
) : KgpCommonToolArgumentsBuilder(level), CommonCompilerArguments.Builder {
    override fun <V> get(key: CommonCompilerArguments.CommonCompilerArgument<V>): V = getArgument(key)
    override fun <V> set(key: CommonCompilerArguments.CommonCompilerArgument<V>, value: V) = setArgument(key, value)

    /** Returns the value of [key] if it was set, otherwise [defaultValue]. */
    fun <V> getOrDefault(key: CommonCompilerArguments.CommonCompilerArgument<V>, defaultValue: V): V =
        if (isSet(key)) getArgument(key) else defaultValue

    @Deprecated(DEPRECATED_CONTAINS, ReplaceWith("isSet(key)"), level = DeprecationLevel.ERROR)
    override fun contains(key: CommonCompilerArguments.CommonCompilerArgument<*>): Boolean = isSet(key)
}

internal class KgpJvmCompilerArgumentsBuilder :
    KgpCommonCompilerArgumentsBuilder(BtaArgumentLevel.JVM),
    JvmCompilerArguments.Builder {
    override fun <V> get(key: JvmCompilerArguments.JvmCompilerArgument<V>): V = getArgument(key)
    override fun <V> set(key: JvmCompilerArguments.JvmCompilerArgument<V>, value: V) = setArgument(key, value)

    /** Returns the value of [key] if it was set, otherwise [defaultValue]. */
    fun <V> getOrDefault(key: JvmCompilerArguments.JvmCompilerArgument<V>, defaultValue: V): V =
        if (isSet(key)) getArgument(key) else defaultValue

    @Deprecated(DEPRECATED_CONTAINS, ReplaceWith("isSet(key)"), level = DeprecationLevel.ERROR)
    override fun contains(key: JvmCompilerArguments.JvmCompilerArgument<*>): Boolean = isSet(key)
}

internal class KgpMetadataArgumentsBuilder :
    KgpCommonCompilerArgumentsBuilder(BtaArgumentLevel.METADATA),
    MetadataArguments.Builder {
    override fun <V> get(key: MetadataArguments.MetadataArgument<V>): V = getArgument(key)
    override fun <V> set(key: MetadataArguments.MetadataArgument<V>, value: V) = setArgument(key, value)
}

internal abstract class KgpCommonKlibBasedArgumentsBuilder(
    level: BtaArgumentLevel,
) : KgpCommonCompilerArgumentsBuilder(level),
    CommonKlibBasedArguments.Builder,
    CommonKlibBasedArgumentsKlibArguments.Builder,
    CommonKlibBasedArgumentsLinkingArguments.Builder {
    override fun <V> get(key: CommonKlibBasedArguments.CommonKlibBasedArgument<V>): V = getArgument(key)
    override fun <V> set(key: CommonKlibBasedArguments.CommonKlibBasedArgument<V>, value: V) = setArgument(key, value)

    override fun <V> get(key: CommonKlibBasedArgumentsKlibArguments.CommonKlibBasedArgumentsKlibArgument<V>): V = getArgument(key)
    override fun <V> set(key: CommonKlibBasedArgumentsKlibArguments.CommonKlibBasedArgumentsKlibArgument<V>, value: V) =
        setArgument(key, value)

    override fun <V> get(key: CommonKlibBasedArgumentsLinkingArguments.CommonKlibBasedArgumentsLinkingArgument<V>): V = getArgument(key)
    override fun <V> set(key: CommonKlibBasedArgumentsLinkingArguments.CommonKlibBasedArgumentsLinkingArgument<V>, value: V) =
        setArgument(key, value)
}

internal abstract class KgpCommonJsAndWasmArgumentsBuilder(
    level: BtaArgumentLevel,
) : KgpCommonKlibBasedArgumentsBuilder(level),
    CommonJsAndWasmArguments.Builder,
    CommonJsAndWasmCompilerKlibArguments.Builder,
    CommonJsAndWasmCompilerLinkingArguments.Builder {
    override fun <V> get(key: CommonJsAndWasmArguments.CommonJsAndWasmArgument<V>): V = getArgument(key)
    override fun <V> set(key: CommonJsAndWasmArguments.CommonJsAndWasmArgument<V>, value: V) = setArgument(key, value)

    override fun <V> get(key: CommonJsAndWasmCompilerKlibArguments.CommonJsAndWasmCompilerKlibArgument<V>): V = getArgument(key)
    override fun <V> set(key: CommonJsAndWasmCompilerKlibArguments.CommonJsAndWasmCompilerKlibArgument<V>, value: V) =
        setArgument(key, value)

    override fun <V> get(key: CommonJsAndWasmCompilerLinkingArguments.CommonJsAndWasmCompilerLinkingArgument<V>): V = getArgument(key)
    override fun <V> set(key: CommonJsAndWasmCompilerLinkingArguments.CommonJsAndWasmCompilerLinkingArgument<V>, value: V) =
        setArgument(key, value)
}

internal abstract class KgpJsArgumentsBuilder(
    level: BtaArgumentLevel,
) : KgpCommonJsAndWasmArgumentsBuilder(level),
    JsCompilerArguments.Builder {
    override fun <V> get(key: JsCompilerArguments.JsCompilerArgument<V>): V = getArgument(key)
    override fun <V> set(key: JsCompilerArguments.JsCompilerArgument<V>, value: V) = setArgument(key, value)
}

internal class KgpJsKlibArgumentsBuilder :
    KgpJsArgumentsBuilder(BtaArgumentLevel.JS_KLIB),
    JsCompilerKlibArguments.Builder {
    override fun <V> get(key: JsCompilerKlibArguments.JsCompilerKlibArgument<V>): V = getArgument(key)
    override fun <V> set(key: JsCompilerKlibArguments.JsCompilerKlibArgument<V>, value: V) = setArgument(key, value)
}

internal class KgpJsLinkingArgumentsBuilder :
    KgpJsArgumentsBuilder(BtaArgumentLevel.JS_LINKING),
    JsCompilerLinkingArguments.Builder {
    override fun <V> get(key: JsCompilerLinkingArguments.JsCompilerLinkingArgument<V>): V = getArgument(key)
    override fun <V> set(key: JsCompilerLinkingArguments.JsCompilerLinkingArgument<V>, value: V) = setArgument(key, value)
}

internal abstract class KgpWasmArgumentsBuilder(
    level: BtaArgumentLevel,
) : KgpCommonJsAndWasmArgumentsBuilder(level),
    WasmCompilerArguments.Builder {
    override fun <V> get(key: WasmCompilerArguments.WasmCompilerArgument<V>): V = getArgument(key)
    override fun <V> set(key: WasmCompilerArguments.WasmCompilerArgument<V>, value: V) = setArgument(key, value)
}

internal class KgpWasmKlibArgumentsBuilder :
    KgpWasmArgumentsBuilder(BtaArgumentLevel.WASM_KLIB),
    WasmCompilerKlibArguments.Builder {
    override fun <V> get(key: WasmCompilerKlibArguments.WasmCompilerKlibArgument<V>): V = getArgument(key)
    override fun <V> set(key: WasmCompilerKlibArguments.WasmCompilerKlibArgument<V>, value: V) = setArgument(key, value)
}

internal class KgpWasmLinkingArgumentsBuilder :
    KgpWasmArgumentsBuilder(BtaArgumentLevel.WASM_LINKING),
    WasmCompilerLinkingArguments.Builder {
    override fun <V> get(key: WasmCompilerLinkingArguments.WasmCompilerLinkingArgument<V>): V = getArgument(key)
    override fun <V> set(key: WasmCompilerLinkingArguments.WasmCompilerLinkingArgument<V>, value: V) = setArgument(key, value)
}
