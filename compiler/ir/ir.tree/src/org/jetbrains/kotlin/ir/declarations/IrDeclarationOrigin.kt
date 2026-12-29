/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.declarations

import org.jetbrains.kotlin.GeneratedDeclarationKey
import kotlin.reflect.KProperty

interface IrDeclarationOrigin {
    val name: String
    val isSynthetic: Boolean
        get() = false

    /**
     * The members are serialized to KLIBs by name, so adding, removing or renaming one affects KLIB compatibility.
     * Their set is pinned by `IrDeclarationOriginDeserializationTest`; update it only after consulting the Kotlin Common Backend team.
     */
    companion object {
        val DEFINED by IrDeclarationOriginImpl.Regular
        val FAKE_OVERRIDE by IrDeclarationOriginImpl.Regular
        val FOR_LOOP_ITERATOR by IrDeclarationOriginImpl.Regular
        val FOR_LOOP_VARIABLE by IrDeclarationOriginImpl.Regular
        val FOR_LOOP_IMPLICIT_VARIABLE by IrDeclarationOriginImpl.Regular
        val PROPERTY_BACKING_FIELD by IrDeclarationOriginImpl.Regular
        val DEFAULT_PROPERTY_ACCESSOR by IrDeclarationOriginImpl.Regular
        val LATEINIT_VAL_ACCESSOR by IrDeclarationOriginImpl.Regular
        val LOWERED_LATEINIT_VAL_ACCESSOR by IrDeclarationOriginImpl.Regular
        val DELEGATE by IrDeclarationOriginImpl.Synthetic
        val PROPERTY_DELEGATE by IrDeclarationOriginImpl.Regular
        val DELEGATED_PROPERTY_ACCESSOR by IrDeclarationOriginImpl.Regular
        val DELEGATED_MEMBER by IrDeclarationOriginImpl.Regular
        val ENUM_CLASS_SPECIAL_MEMBER by IrDeclarationOriginImpl.Regular
        val FUNCTION_FOR_DEFAULT_PARAMETER by IrDeclarationOriginImpl.Synthetic
        val MASK_FOR_DEFAULT_FUNCTION by IrDeclarationOriginImpl.Synthetic
        val DEFAULT_CONSTRUCTOR_MARKER by IrDeclarationOriginImpl.Synthetic
        val SYNTHETIC_CONSTRUCTOR_MARKER by IrDeclarationOriginImpl.Synthetic
        val METHOD_HANDLER_IN_DEFAULT_FUNCTION by IrDeclarationOriginImpl.Synthetic
        val MOVED_DISPATCH_RECEIVER by IrDeclarationOriginImpl.Regular
        val MOVED_EXTENSION_RECEIVER by IrDeclarationOriginImpl.Regular
        val MOVED_CONTEXT_RECEIVER by IrDeclarationOriginImpl.Regular

        val FILE_CLASS by IrDeclarationOriginImpl.Regular
        val SYNTHETIC_FILE_CLASS by IrDeclarationOriginImpl.Synthetic
        val JVM_MULTIFILE_CLASS by IrDeclarationOriginImpl.Regular
        val ERROR_CLASS by IrDeclarationOriginImpl.Regular

        val SCRIPT_CLASS by IrDeclarationOriginImpl.Regular
        val SCRIPT_THIS_RECEIVER by IrDeclarationOriginImpl.Regular
        val SCRIPT_STATEMENT by IrDeclarationOriginImpl.Regular
        val SCRIPT_EARLIER_SCRIPTS by IrDeclarationOriginImpl.Regular
        val SCRIPT_CALL_PARAMETER by IrDeclarationOriginImpl.Regular
        val SCRIPT_IMPLICIT_RECEIVER by IrDeclarationOriginImpl.Regular
        val SCRIPT_PROVIDED_PROPERTY by IrDeclarationOriginImpl.Regular
        val SCRIPT_RESULT_PROPERTY by IrDeclarationOriginImpl.Regular
        val REPL_EVAL_FUNCTION by IrDeclarationOriginImpl.Regular
        val REPL_FROM_OTHER_SNIPPET by IrDeclarationOriginImpl.Regular
        val GENERATED_DATA_CLASS_MEMBER by IrDeclarationOriginImpl.Regular
        val GENERATED_INLINE_CLASS_MEMBER by IrDeclarationOriginImpl.Regular
        val GENERATED_FULL_VALUE_CLASS_MEMBER by IrDeclarationOriginImpl.Regular
        val LOCAL_FUNCTION by IrDeclarationOriginImpl.Regular
        val LOCAL_FUNCTION_FOR_LAMBDA by IrDeclarationOriginImpl.Regular
        val CATCH_PARAMETER by IrDeclarationOriginImpl.Regular
        val UNDERSCORE_PARAMETER by IrDeclarationOriginImpl.Regular
        val DESTRUCTURED_OBJECT_PARAMETER by IrDeclarationOriginImpl.Regular
        val INSTANCE_RECEIVER by IrDeclarationOriginImpl.Regular
        val PRIMARY_CONSTRUCTOR_PARAMETER by IrDeclarationOriginImpl.Regular
        val IR_DESTRUCTURED_PARAMETER_VARIABLE by IrDeclarationOriginImpl.Regular
        val IR_TEMPORARY_VARIABLE by IrDeclarationOriginImpl.Regular
        val IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER by IrDeclarationOriginImpl.Regular
        val IR_TEMPORARY_VARIABLE_FOR_INLINED_EXTENSION_RECEIVER by IrDeclarationOriginImpl.Regular
        val IR_EXTERNAL_DECLARATION_STUB by IrDeclarationOriginImpl.Regular
        val IR_EXTERNAL_JAVA_DECLARATION_STUB by IrDeclarationOriginImpl.Regular
        val IR_BUILTINS_STUB by IrDeclarationOriginImpl.Regular
        val BRIDGE by IrDeclarationOriginImpl.Synthetic
        val BRIDGE_SPECIAL by IrDeclarationOriginImpl.Regular
        val GENERATED_SETTER_GETTER by IrDeclarationOriginImpl.Synthetic

        val FIELD_FOR_ENUM_ENTRY by IrDeclarationOriginImpl.Regular
        val SYNTHETIC_HELPER_FOR_ENUM_VALUES by IrDeclarationOriginImpl.Synthetic
        val SYNTHETIC_HELPER_FOR_ENUM_ENTRIES by IrDeclarationOriginImpl.Synthetic
        val FIELD_FOR_ENUM_VALUES by IrDeclarationOriginImpl.Synthetic
        val FIELD_FOR_ENUM_ENTRIES by IrDeclarationOriginImpl.Synthetic
        val PROPERTY_FOR_ENUM_ENTRIES by IrDeclarationOriginImpl.Regular
        val FIELD_FOR_OBJECT_INSTANCE by IrDeclarationOriginImpl.Regular
        val FIELD_FOR_CLASS_CONTEXT_RECEIVER by IrDeclarationOriginImpl.Synthetic

        val ADAPTER_FOR_CALLABLE_REFERENCE by IrDeclarationOriginImpl.Synthetic
        val ADAPTER_PARAMETER_FOR_CALLABLE_REFERENCE by IrDeclarationOriginImpl.Regular
        val ADAPTER_FOR_SUSPEND_CONVERSION by IrDeclarationOriginImpl.Synthetic
        val ADAPTER_PARAMETER_FOR_SUSPEND_CONVERSION by IrDeclarationOriginImpl.Regular
        val ADAPTER_FOR_FUN_INTERFACE_CONSTRUCTOR by IrDeclarationOriginImpl.Synthetic

        val GENERATED_SAM_IMPLEMENTATION by IrDeclarationOriginImpl.Regular
        val SYNTHETIC_GENERATED_SAM_IMPLEMENTATION by IrDeclarationOriginImpl.Synthetic

        val SYNTHETIC_JAVA_PROPERTY_DELEGATE by IrDeclarationOriginImpl.Synthetic

        val FIELD_FOR_OUTER_THIS by IrDeclarationOriginImpl.Synthetic
        val CONTINUATION by IrDeclarationOriginImpl.Synthetic
        val LOWERED_SUSPEND_FUNCTION by IrDeclarationOriginImpl.Synthetic

        val SHARED_VARIABLE_IN_EVALUATOR_FRAGMENT by IrDeclarationOriginImpl.Synthetic

        /**
         * Used on synthetic accessor functions generated in place of references to e.g. private symbols in non-private inline functions,
         * or `super` calls from lambdas and inline functions.
         */
        val SYNTHETIC_ACCESSOR by IrDeclarationOriginImpl.Synthetic

        val SYNTHETIC_ACCESSOR_CAPTURED_TYPE_PARAMETER by IrDeclarationOriginImpl.Synthetic

        /**
         * Created by `Fir2IrDeclarationStorage.fillUnboundSymbols()` to handle the code fragment
         * in the middle of code compile of `KaCompilerFacility`.
         */
        val FILLED_FOR_UNBOUND_SYMBOL by IrDeclarationOriginImpl.Regular

        val INLINE_LAMBDA by IrDeclarationOriginImpl.Regular

        /**
         * Used on synthetic `invoke` methods for `[K][Suspend]FunctionN` interfaces.
         */
        val FUNCTION_INTERFACE_MEMBER by IrDeclarationOriginImpl.Regular

        val STUB_FOR_LENIENT by IrDeclarationOriginImpl.Synthetic

        val STUB_FOR_TYPE_SWITCH by IrDeclarationOriginImpl.Synthetic

        val VERSION_OVERLOAD_WRAPPER by IrDeclarationOriginImpl.Regular

        val LAMBDA_EXTENSION_RECEIVER by IrDeclarationOriginImpl.Regular
    }

    /**
     * [pluginKey] may be null if declaration with this origin was deserialized from klib
     */
    class GeneratedByPlugin private constructor(val pluginId: String, val pluginKey: GeneratedDeclarationKey?) : IrDeclarationOrigin {
        constructor(pluginKey: GeneratedDeclarationKey) : this(pluginKey::class.qualifiedName!!, pluginKey)

        companion object {
            fun fromSerializedString(name: String): GeneratedByPlugin? {
                val pluginId = name.removeSurrounding("GENERATED[", "]").takeIf { it != name } ?: return null
                return GeneratedByPlugin(pluginId, pluginKey = null)
            }
        }

        override val name: String
            get() = "GENERATED[${pluginId}]"

        override fun toString(): String = name

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is GeneratedByPlugin) return false
            return pluginKey == other.pluginKey
        }

        override fun hashCode(): Int = pluginKey.hashCode()
    }

    /**
     * [pluginKeys] may be empty if declaration with this origin was deserialized from klib
     */
    class SharedByPlugins private constructor(
        val pluginIds: Set<String>,
        val pluginKeys: Set<GeneratedDeclarationKey>,
    ) : IrDeclarationOrigin {
        constructor(pluginKeys: Set<GeneratedDeclarationKey>) : this(
            pluginKeys.mapTo(mutableSetOf()) { it::class.qualifiedName!! },
            pluginKeys
        )

        companion object {
            fun fromSerializedString(name: String): SharedByPlugins? {
                val pluginIds = name.removeSurrounding("SHARED[", "]").takeIf { it != name } ?: return null
                return SharedByPlugins(pluginIds.split(",").toSet(), pluginKeys = emptySet())
            }
        }

        override val name: String
            get() = "SHARED[${pluginIds.joinToString(",")}]"

        override fun toString(): String = name

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is SharedByPlugins) return false
            return pluginIds == other.pluginIds && pluginKeys == other.pluginKeys
        }

        override fun hashCode(): Int {
            return 31 * pluginIds.hashCode() + pluginKeys.hashCode()
        }
    }
}

class IrDeclarationOriginImpl(
    override val name: String,
    override val isSynthetic: Boolean = false
) : IrDeclarationOrigin {
    override fun toString(): String = name
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is IrDeclarationOriginImpl) return false

        if (name != other.name) return false

        return true
    }

    override fun hashCode(): Int = name.hashCode()

    /**
     * Lazy is required here to avoid initialization loop between this class and [IrDeclarationOrigin].
     * Otherwise, if one thread tries to use this (or [Synthetic]) delegate or directly instantiate [IrDeclarationOriginImpl],
     * while thread would try to access [IrDeclarationOrigin.Companion], it could lead to dead-lock, as one thread would
     * wait while [IrDeclarationOriginImpl] is initialized to proceed with [IrDeclarationOrigin.Companion] initialization,
     * and other would wait while [IrDeclarationOrigin] is initialized as it's super-interface of [IrDeclarationOrigin]
     * which has default methods (and so must be initialized before class).
     */
    object Regular {
        operator fun provideDelegate(thisRef: Any?, property: KProperty<*>): Lazy<IrDeclarationOrigin> =
            lazy { IrDeclarationOriginImpl(property.name) }
    }

    object Synthetic {
        operator fun provideDelegate(thisRef: Any?, property: KProperty<*>) : Lazy<IrDeclarationOrigin> =
            lazy { IrDeclarationOriginImpl(property.name, isSynthetic = true) }
    }
}

inline fun IrDeclarationOrigin.toPluginKey(predicate: (GeneratedDeclarationKey) -> Boolean): GeneratedDeclarationKey? {
    return when (this) {
        is IrDeclarationOrigin.GeneratedByPlugin -> pluginKey?.takeIf { predicate(it) }
        is IrDeclarationOrigin.SharedByPlugins -> pluginKeys.singleOrNull { predicate(it) }
        else -> null
    }
}

inline fun <reified T : GeneratedDeclarationKey> IrDeclarationOrigin.toPluginKey(): T? {
    return toPluginKey { it is T } as? T
}
