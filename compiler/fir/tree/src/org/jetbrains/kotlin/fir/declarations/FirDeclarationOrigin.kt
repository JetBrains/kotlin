/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.declarations

import org.jetbrains.kotlin.GeneratedDeclarationKey
import org.jetbrains.kotlin.fir.declarations.utils.FirScriptCustomizationKind
import org.jetbrains.kotlin.fir.extensions.FirExtensionApiInternals

sealed class FirDeclarationOrigin(
    private val displayName: String? = null,
    val fromSupertypes: Boolean = false,
    val generated: Boolean = false,
    val fromSource: Boolean = false,
    val generatedAnyMethod: Boolean = false,
) {
    object Source : FirDeclarationOrigin(fromSource = true)
    object Library : FirDeclarationOrigin()
    object Precompiled : FirDeclarationOrigin() // currently used for incremental compilation
    object BuiltIns : FirDeclarationOrigin()
    object BuiltInsFallback : FirDeclarationOrigin()
    sealed class Java(displayName: String, fromSource: Boolean = false, generated: Boolean = false) :
        FirDeclarationOrigin(displayName, fromSource = fromSource, generated = generated) {
        object Source : Java("Java(Source)", fromSource = true)
        object Library : Java("Java(Library)")
        class Plugin(val key: GeneratedDeclarationKey) : Java(displayName = "Java(Plugin[$key])", generated = true) {
            override fun equals(other: Any?): Boolean {
                if (this === other) return true
                if (other !is Plugin) return false
                return key == other.key
            }

            override fun hashCode(): Int = key.hashCode()
        }

        val sourceOrGenerated: Boolean get() = fromSource || generated
    }

    val isBuiltIns: Boolean get() = this == BuiltIns || this == BuiltInsFallback

    sealed class Synthetic(generatedAnyMethod: Boolean = false) : FirDeclarationOrigin(generatedAnyMethod = generatedAnyMethod) {
        object DataClassMember : Synthetic(generatedAnyMethod = true)
        object InlineClassMember : Synthetic(generatedAnyMethod = true)
        object FullValueClassMember : Synthetic(generatedAnyMethod = true)
        object RichErrorClassMember : Synthetic(generatedAnyMethod = true)
        object JavaProperty : Synthetic()
        object DelegateField : Synthetic()
        object PluginFile : Synthetic()
        object Builtins : Synthetic()
        object Error : Synthetic()
        object TypeAliasConstructor : Synthetic()
        object FakeFunction : Synthetic()
        object ForwardDeclaration : Synthetic()

        /**
         * The container of a destructuring declaration that is not a statement of a body: a script top-level one, or a top-level or
         * member one outside of scripts. It holds the initializer and the annotations of the declaration, and the entries are
         * initialized from it.
         *
         * A script top-level container is a local variable of the script. A container outside of scripts is a private property: such
         * declarations are not allowed (`NON_LOCAL_DESTRUCTURING_DECLARATION`), but their entries are still desugared into properties.
         * Containers of local destructuring declarations have the [Source] origin.
         */
        object DestructuringDeclarationContainer : Synthetic()
        object FakeHiddenInPreparationForNewJdk : Synthetic()
        object ImplicitWhenSubject : Synthetic()

        /**
         * A type parameter created for a `where` constraint whose subject is not a declared type parameter of the declaration,
         * as if it were declared. It follows the declared type parameters, its source is a
         * [KtFakeSourceElementKind.DanglingTypeParameter][org.jetbrains.kotlin.KtFakeSourceElementKind.DanglingTypeParameter] one on
         * the first constraint subject with its name, and its bounds and annotations come from all constraints with this subject.
         *
         * Such type parameters are reported as `NAME_IN_CONSTRAINT_IS_NOT_A_TYPE_PARAMETER`.
         */
        object DanglingTypeParameter : Synthetic()

        // REPL synthetic constructs.
        object ReplContainerClass : Synthetic()
        object ReplEvalFunction : Synthetic()
    }

    object DynamicScope : FirDeclarationOrigin()
    object SamConstructor : FirDeclarationOrigin()
    sealed class Enhancement(displayName: String, generated: Boolean) : FirDeclarationOrigin(displayName, generated = generated) {
        class Plugin(val key: GeneratedDeclarationKey) : Enhancement(displayName = "Enhancement(Plugin[$key])", generated = true) {
            override fun equals(other: Any?): Boolean {
                if (this === other) return true
                if (other !is Java.Plugin) return false
                return key == other.key
            }

            override fun hashCode(): Int = key.hashCode()
        }

        companion object : Enhancement(displayName = "Enhancement", generated = false)
    }

    companion object {
        private fun Enhancement(key: GeneratedDeclarationKey? = null): Enhancement = key?.let { Enhancement.Plugin(key) } ?: Enhancement

        fun Enhancement(origin: FirDeclarationOrigin): Enhancement = when (origin) {
            is Plugin -> Enhancement(origin.key)
            is Java.Plugin -> Enhancement(origin.key)
            else -> Enhancement
        }
    }

    object ImportedFromObjectOrStatic : FirDeclarationOrigin()
    sealed class SubstitutionOverride(displayName: String) : FirDeclarationOrigin(displayName, fromSupertypes = true) {
        object DeclarationSite : SubstitutionOverride("SubstitutionOverride(DeclarationSite)")
        object CallSite : SubstitutionOverride("SubstitutionOverride(CallSite)")
    }

    object IntersectionOverride : FirDeclarationOrigin(fromSupertypes = true)
    object Delegated : FirDeclarationOrigin()
    object RenamedForOverride : FirDeclarationOrigin()
    object WrappedIntegerOperator : FirDeclarationOrigin()
    sealed class ScriptCustomization(val kind: FirScriptCustomizationKind) : FirDeclarationOrigin() {
        object Default : ScriptCustomization(FirScriptCustomizationKind.DEFAULT)
        object ResultProperty : ScriptCustomization(FirScriptCustomizationKind.RESULT_PROPERTY)
        object Parameter : ScriptCustomization(FirScriptCustomizationKind.PARAMETER)
        object ParameterFromBaseClass : ScriptCustomization(FirScriptCustomizationKind.PARAMETER_FROM_BASE_CLASS)
    }

    object FromOtherReplSnippet : FirDeclarationOrigin(fromSource = false)
    object ForeignValue : FirDeclarationOrigin(fromSource = false)

    class Plugin(val key: GeneratedDeclarationKey) : FirDeclarationOrigin(displayName = "Plugin[$key]", generated = true) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Plugin) return false
            return key == other.key
        }

        override fun hashCode(): Int = key.hashCode()

        /** Used for compiler generated, shared companion objects from `FirDeclarationGenerationExtension.needsCompanionObject()`. */
        class SharedCompanion
        /** Must only be created by compiler. */
        @FirExtensionApiInternals constructor(
            /** Keys of FIR extensions which needed a companion object. */
            val keys: Set<GeneratedDeclarationKey>,
        ) : FirDeclarationOrigin(displayName = "Plugin.Shared[$keys]", generated = true)
    }

    override fun toString(): String {
        return displayName ?: this::class.simpleName!!
    }
}

val GeneratedDeclarationKey.origin: FirDeclarationOrigin
    get() = FirDeclarationOrigin.Plugin(this)

inline fun FirDeclarationOrigin.toPluginKey(predicate: (GeneratedDeclarationKey) -> Boolean): GeneratedDeclarationKey? {
    return when (this) {
        is FirDeclarationOrigin.Plugin -> key.takeIf { predicate(it) }
        is FirDeclarationOrigin.Plugin.SharedCompanion -> keys.singleOrNull { predicate(it) }
        else -> null
    }
}

inline fun <reified T : GeneratedDeclarationKey> FirDeclarationOrigin.toPluginKey(): T? {
    return toPluginKey { it is T } as? T
}

/**
 * @return **true** if a declaration with [this] origin can be in not fully resolved state
 */
val FirDeclarationOrigin.isLazyResolvable: Boolean
    get() = when (this) {
        is FirDeclarationOrigin.Source,
        is FirDeclarationOrigin.ImportedFromObjectOrStatic,
        is FirDeclarationOrigin.Delegated,
        is FirDeclarationOrigin.Synthetic,
        is FirDeclarationOrigin.SubstitutionOverride,
        is FirDeclarationOrigin.SamConstructor,
        is FirDeclarationOrigin.WrappedIntegerOperator,
        is FirDeclarationOrigin.IntersectionOverride,
        is FirDeclarationOrigin.ScriptCustomization,
        is FirDeclarationOrigin.Plugin.SharedCompanion,

            // Synthetic Java declarations (like fake overrides) might have an implicit return type,
            // so lazy resolution is required to calculate it
        is FirDeclarationOrigin.Enhancement,
            -> true

        else -> false
    }
