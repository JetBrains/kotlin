/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("UNCHECKED_CAST")

package org.jetbrains.kotlin.compilerRunner.btapi.arguments

import org.jetbrains.kotlin.buildtools.api.KotlinReleaseVersion
import org.jetbrains.kotlin.buildtools.api.arguments.*
import java.lang.reflect.Modifier

/**
 * ID of a Build Tools API compiler argument (e.g. [CommonToolArguments.VERBOSE] has id `VERBOSE`).
 */
internal typealias BtaArgumentId = String

/**
 * A level of the Build Tools API compiler arguments hierarchy.
 *
 * Each level corresponds to one BTA arguments interface (e.g. [JvmCompilerArguments]) and its key class
 * (e.g. [JvmCompilerArguments.JvmCompilerArgument]).
 *
 * Keys are resolved back to the canonical instances declared in the arguments interfaces,
 * as BTA compatibility wrappers for older compilers compare keys by identity.
 */
internal enum class BtaArgumentLevel(
    private val ownerClass: Class<*>,
    private val keyClass: Class<*>,
    private val idOf: (argumentKey: Any) -> BtaArgumentId,
    private val availableSinceVersionOf: (argumentKey: Any) -> KotlinReleaseVersion,
    private val setter: (builder: CommonToolArguments.Builder, argumentKey: Any, value: Any?) -> Unit,
    private val getter: (builder: CommonToolArguments.Builder, argumentKey: Any) -> Any?,
) {
    TOOL(
        CommonToolArguments::class.java,
        CommonToolArguments.CommonToolArgument::class.java,
        { (it as CommonToolArguments.CommonToolArgument<*>).id },
        { (it as CommonToolArguments.CommonToolArgument<*>).availableSinceVersion },
        { builder, argumentKey, value -> builder[argumentKey as CommonToolArguments.CommonToolArgument<Any?>] = value },
        { builder, argumentKey -> builder[argumentKey as CommonToolArguments.CommonToolArgument<Any?>] },
    ),
    COMMON(
        CommonCompilerArguments::class.java,
        CommonCompilerArguments.CommonCompilerArgument::class.java,
        { (it as CommonCompilerArguments.CommonCompilerArgument<*>).id },
        { (it as CommonCompilerArguments.CommonCompilerArgument<*>).availableSinceVersion },
        { builder, argumentKey, value ->
            (builder as CommonCompilerArguments.Builder)[argumentKey as CommonCompilerArguments.CommonCompilerArgument<Any?>] = value
        },
        { builder, argumentKey ->
            (builder as CommonCompilerArguments.Builder)[argumentKey as CommonCompilerArguments.CommonCompilerArgument<Any?>]
        },
    ),
    JVM(
        JvmCompilerArguments::class.java,
        JvmCompilerArguments.JvmCompilerArgument::class.java,
        { (it as JvmCompilerArguments.JvmCompilerArgument<*>).id },
        { (it as JvmCompilerArguments.JvmCompilerArgument<*>).availableSinceVersion },
        { builder, argumentKey, value ->
            (builder as JvmCompilerArguments.Builder)[argumentKey as JvmCompilerArguments.JvmCompilerArgument<Any?>] = value
        },
        { builder, argumentKey ->
            (builder as JvmCompilerArguments.Builder)[argumentKey as JvmCompilerArguments.JvmCompilerArgument<Any?>]
        },
    ),
    METADATA(
        MetadataArguments::class.java,
        MetadataArguments.MetadataArgument::class.java,
        { (it as MetadataArguments.MetadataArgument<*>).id },
        { (it as MetadataArguments.MetadataArgument<*>).availableSinceVersion },
        { builder, argumentKey, value ->
            (builder as MetadataArguments.Builder)[argumentKey as MetadataArguments.MetadataArgument<Any?>] = value
        },
        { builder, argumentKey -> (builder as MetadataArguments.Builder)[argumentKey as MetadataArguments.MetadataArgument<Any?>] },
    ),
    COMMON_KLIB_BASED(
        CommonKlibBasedArguments::class.java,
        CommonKlibBasedArguments.CommonKlibBasedArgument::class.java,
        { (it as CommonKlibBasedArguments.CommonKlibBasedArgument<*>).id },
        { (it as CommonKlibBasedArguments.CommonKlibBasedArgument<*>).availableSinceVersion },
        { builder, argumentKey, value ->
            (builder as CommonKlibBasedArguments.Builder)[argumentKey as CommonKlibBasedArguments.CommonKlibBasedArgument<Any?>] = value
        },
        { builder, argumentKey ->
            (builder as CommonKlibBasedArguments.Builder)[argumentKey as CommonKlibBasedArguments.CommonKlibBasedArgument<Any?>]
        },
    ),
    COMMON_KLIB_BASED_KLIB(
        CommonKlibBasedArgumentsKlibArguments::class.java,
        CommonKlibBasedArgumentsKlibArguments.CommonKlibBasedArgumentsKlibArgument::class.java,
        { (it as CommonKlibBasedArgumentsKlibArguments.CommonKlibBasedArgumentsKlibArgument<*>).id },
        { (it as CommonKlibBasedArgumentsKlibArguments.CommonKlibBasedArgumentsKlibArgument<*>).availableSinceVersion },
        { builder, argumentKey, value ->
            (builder as CommonKlibBasedArgumentsKlibArguments.Builder)[
                argumentKey as CommonKlibBasedArgumentsKlibArguments.CommonKlibBasedArgumentsKlibArgument<Any?>
            ] = value
        },
        { builder, argumentKey ->
            (builder as CommonKlibBasedArgumentsKlibArguments.Builder)[
                argumentKey as CommonKlibBasedArgumentsKlibArguments.CommonKlibBasedArgumentsKlibArgument<Any?>
            ]
        },
    ),
    COMMON_KLIB_BASED_LINKING(
        CommonKlibBasedArgumentsLinkingArguments::class.java,
        CommonKlibBasedArgumentsLinkingArguments.CommonKlibBasedArgumentsLinkingArgument::class.java,
        { (it as CommonKlibBasedArgumentsLinkingArguments.CommonKlibBasedArgumentsLinkingArgument<*>).id },
        { (it as CommonKlibBasedArgumentsLinkingArguments.CommonKlibBasedArgumentsLinkingArgument<*>).availableSinceVersion },
        { builder, argumentKey, value ->
            (builder as CommonKlibBasedArgumentsLinkingArguments.Builder)[
                argumentKey as CommonKlibBasedArgumentsLinkingArguments.CommonKlibBasedArgumentsLinkingArgument<Any?>
            ] = value
        },
        { builder, argumentKey ->
            (builder as CommonKlibBasedArgumentsLinkingArguments.Builder)[
                argumentKey as CommonKlibBasedArgumentsLinkingArguments.CommonKlibBasedArgumentsLinkingArgument<Any?>
            ]
        },
    ),
    COMMON_JS_AND_WASM(
        CommonJsAndWasmArguments::class.java,
        CommonJsAndWasmArguments.CommonJsAndWasmArgument::class.java,
        { (it as CommonJsAndWasmArguments.CommonJsAndWasmArgument<*>).id },
        { (it as CommonJsAndWasmArguments.CommonJsAndWasmArgument<*>).availableSinceVersion },
        { builder, argumentKey, value ->
            (builder as CommonJsAndWasmArguments.Builder)[argumentKey as CommonJsAndWasmArguments.CommonJsAndWasmArgument<Any?>] = value
        },
        { builder, argumentKey ->
            (builder as CommonJsAndWasmArguments.Builder)[argumentKey as CommonJsAndWasmArguments.CommonJsAndWasmArgument<Any?>]
        },
    ),
    COMMON_JS_AND_WASM_KLIB(
        CommonJsAndWasmCompilerKlibArguments::class.java,
        CommonJsAndWasmCompilerKlibArguments.CommonJsAndWasmCompilerKlibArgument::class.java,
        { (it as CommonJsAndWasmCompilerKlibArguments.CommonJsAndWasmCompilerKlibArgument<*>).id },
        { (it as CommonJsAndWasmCompilerKlibArguments.CommonJsAndWasmCompilerKlibArgument<*>).availableSinceVersion },
        { builder, argumentKey, value ->
            (builder as CommonJsAndWasmCompilerKlibArguments.Builder)[
                argumentKey as CommonJsAndWasmCompilerKlibArguments.CommonJsAndWasmCompilerKlibArgument<Any?>
            ] = value
        },
        { builder, argumentKey ->
            (builder as CommonJsAndWasmCompilerKlibArguments.Builder)[
                argumentKey as CommonJsAndWasmCompilerKlibArguments.CommonJsAndWasmCompilerKlibArgument<Any?>
            ]
        },
    ),
    COMMON_JS_AND_WASM_LINKING(
        CommonJsAndWasmCompilerLinkingArguments::class.java,
        CommonJsAndWasmCompilerLinkingArguments.CommonJsAndWasmCompilerLinkingArgument::class.java,
        { (it as CommonJsAndWasmCompilerLinkingArguments.CommonJsAndWasmCompilerLinkingArgument<*>).id },
        { (it as CommonJsAndWasmCompilerLinkingArguments.CommonJsAndWasmCompilerLinkingArgument<*>).availableSinceVersion },
        { builder, argumentKey, value ->
            (builder as CommonJsAndWasmCompilerLinkingArguments.Builder)[
                argumentKey as CommonJsAndWasmCompilerLinkingArguments.CommonJsAndWasmCompilerLinkingArgument<Any?>
            ] = value
        },
        { builder, argumentKey ->
            (builder as CommonJsAndWasmCompilerLinkingArguments.Builder)[
                argumentKey as CommonJsAndWasmCompilerLinkingArguments.CommonJsAndWasmCompilerLinkingArgument<Any?>
            ]
        },
    ),
    JS(
        JsCompilerArguments::class.java,
        JsCompilerArguments.JsCompilerArgument::class.java,
        { (it as JsCompilerArguments.JsCompilerArgument<*>).id },
        { (it as JsCompilerArguments.JsCompilerArgument<*>).availableSinceVersion },
        { builder, argumentKey, value ->
            (builder as JsCompilerArguments.Builder)[argumentKey as JsCompilerArguments.JsCompilerArgument<Any?>] = value
        },
        { builder, argumentKey -> (builder as JsCompilerArguments.Builder)[argumentKey as JsCompilerArguments.JsCompilerArgument<Any?>] },
    ),
    JS_KLIB(
        JsCompilerKlibArguments::class.java,
        JsCompilerKlibArguments.JsCompilerKlibArgument::class.java,
        { (it as JsCompilerKlibArguments.JsCompilerKlibArgument<*>).id },
        { (it as JsCompilerKlibArguments.JsCompilerKlibArgument<*>).availableSinceVersion },
        { builder, argumentKey, value ->
            (builder as JsCompilerKlibArguments.Builder)[argumentKey as JsCompilerKlibArguments.JsCompilerKlibArgument<Any?>] = value
        },
        { builder, argumentKey ->
            (builder as JsCompilerKlibArguments.Builder)[argumentKey as JsCompilerKlibArguments.JsCompilerKlibArgument<Any?>]
        },
    ),
    JS_LINKING(
        JsCompilerLinkingArguments::class.java,
        JsCompilerLinkingArguments.JsCompilerLinkingArgument::class.java,
        { (it as JsCompilerLinkingArguments.JsCompilerLinkingArgument<*>).id },
        { (it as JsCompilerLinkingArguments.JsCompilerLinkingArgument<*>).availableSinceVersion },
        { builder, argumentKey, value ->
            (builder as JsCompilerLinkingArguments.Builder)[
                argumentKey as JsCompilerLinkingArguments.JsCompilerLinkingArgument<Any?>
            ] = value
        },
        { builder, argumentKey ->
            (builder as JsCompilerLinkingArguments.Builder)[argumentKey as JsCompilerLinkingArguments.JsCompilerLinkingArgument<Any?>]
        },
    ),
    WASM(
        WasmCompilerArguments::class.java,
        WasmCompilerArguments.WasmCompilerArgument::class.java,
        { (it as WasmCompilerArguments.WasmCompilerArgument<*>).id },
        { (it as WasmCompilerArguments.WasmCompilerArgument<*>).availableSinceVersion },
        { builder, argumentKey, value ->
            (builder as WasmCompilerArguments.Builder)[argumentKey as WasmCompilerArguments.WasmCompilerArgument<Any?>] = value
        },
        { builder, argumentKey ->
            (builder as WasmCompilerArguments.Builder)[argumentKey as WasmCompilerArguments.WasmCompilerArgument<Any?>]
        },
    ),
    WASM_KLIB(
        WasmCompilerKlibArguments::class.java,
        WasmCompilerKlibArguments.WasmCompilerKlibArgument::class.java,
        { (it as WasmCompilerKlibArguments.WasmCompilerKlibArgument<*>).id },
        { (it as WasmCompilerKlibArguments.WasmCompilerKlibArgument<*>).availableSinceVersion },
        { builder, argumentKey, value ->
            (builder as WasmCompilerKlibArguments.Builder)[argumentKey as WasmCompilerKlibArguments.WasmCompilerKlibArgument<Any?>] = value
        },
        { builder, argumentKey ->
            (builder as WasmCompilerKlibArguments.Builder)[argumentKey as WasmCompilerKlibArguments.WasmCompilerKlibArgument<Any?>]
        },
    ),
    WASM_LINKING(
        WasmCompilerLinkingArguments::class.java,
        WasmCompilerLinkingArguments.WasmCompilerLinkingArgument::class.java,
        { (it as WasmCompilerLinkingArguments.WasmCompilerLinkingArgument<*>).id },
        { (it as WasmCompilerLinkingArguments.WasmCompilerLinkingArgument<*>).availableSinceVersion },
        { builder, argumentKey, value ->
            (builder as WasmCompilerLinkingArguments.Builder)[
                argumentKey as WasmCompilerLinkingArguments.WasmCompilerLinkingArgument<Any?>
            ] = value
        },
        { builder, argumentKey ->
            (builder as WasmCompilerLinkingArguments.Builder)[argumentKey as WasmCompilerLinkingArguments.WasmCompilerLinkingArgument<Any?>]
        },
    ),
    ;

    /**
     * Levels this level directly extends, mirroring the supertypes of its BTA arguments interface
     * (e.g. [JvmCompilerArguments] extends [CommonCompilerArguments]).
     */
    val parents: Set<BtaArgumentLevel>
        get() = when (this) {
            TOOL -> emptySet()
            COMMON -> setOf(TOOL)
            JVM, METADATA, COMMON_KLIB_BASED -> setOf(COMMON)
            COMMON_KLIB_BASED_KLIB, COMMON_KLIB_BASED_LINKING, COMMON_JS_AND_WASM -> setOf(COMMON_KLIB_BASED)
            COMMON_JS_AND_WASM_KLIB -> setOf(COMMON_JS_AND_WASM, COMMON_KLIB_BASED_KLIB)
            COMMON_JS_AND_WASM_LINKING -> setOf(COMMON_JS_AND_WASM, COMMON_KLIB_BASED_LINKING)
            JS, WASM -> setOf(COMMON_JS_AND_WASM)
            JS_KLIB -> setOf(JS, COMMON_JS_AND_WASM_KLIB)
            JS_LINKING -> setOf(JS, COMMON_JS_AND_WASM_LINKING)
            WASM_KLIB -> setOf(WASM, COMMON_JS_AND_WASM_KLIB)
            WASM_LINKING -> setOf(WASM, COMMON_JS_AND_WASM_LINKING)
        }

    /** This level and all levels it extends directly or transitively. */
    val hierarchy: Set<BtaArgumentLevel> by lazy {
        setOf(this) + parents.flatMap { it.hierarchy }
    }

    val argumentsKeysById: Map<BtaArgumentId, Any> by lazy {
        // TODO: generate keys to avoid reflection
        ownerClass.fields
            .filter { Modifier.isStatic(it.modifiers) && keyClass.isAssignableFrom(it.type) }
            .associate { field ->
                val argumentKey = field.get(null)
                idOf(argumentKey) to argumentKey
            }
    }

    fun idOfArgumentKey(btaArgument: Any): BtaArgumentId = idOf(btaArgument)

    fun availableSinceVersion(argumentKey: Any): KotlinReleaseVersion = availableSinceVersionOf(argumentKey)

    fun argumentKeyById(id: BtaArgumentId): Any =
        argumentsKeysById[id] ?: error("Unknown Build Tools API compiler argument '$id' of level $name")

    private val levelsByArgumentId: Map<BtaArgumentId, BtaArgumentLevel> by lazy {
        val result = HashMap<BtaArgumentId, BtaArgumentLevel>()
        for (level in hierarchy) {
            for (id in level.argumentsKeysById.keys) {
                val previous = result.put(id, level)
                check(previous == null) { "Compiler argument id $id is declared in both $previous and $level levels of $this" }
            }
        }
        result
    }

    /**
     * Returns the level within [hierarchy] declaring the argument [argumentId].
     *
     * Ids are unique within a hierarchy, as BTA implementations store arguments by id.
     */
    fun levelByArgumentId(argumentId: BtaArgumentId): BtaArgumentLevel =
        levelsByArgumentId[argumentId] ?: error("Compiler argument $argumentId is not supported by $this arguments")

    /**
     * Sets [value] for [argumentKey] on [builder] using the typed BTA API.
     * [builder] must implement the builder interface of this level.
     */
    fun set(builder: CommonToolArguments.Builder, argumentKey: Any, value: Any?) {
        setter(builder, argumentKey, value)
    }

    /**
     * Gets the value of [argumentKey] from [builder] using the typed BTA API.
     * [builder] must implement the builder interface of this level.
     */
    fun get(builder: CommonToolArguments.Builder, argumentKey: Any): Any? = getter(builder, argumentKey)

    companion object {
        private val byKeyClass: Map<Class<*>, BtaArgumentLevel> = entries.associateBy { it.keyClass }

        fun of(argumentKey: Any): BtaArgumentLevel =
            byKeyClass[argumentKey.javaClass]
                ?: error("Unsupported Build Tools API compiler argument key type: ${argumentKey.javaClass.name}")
    }
}
