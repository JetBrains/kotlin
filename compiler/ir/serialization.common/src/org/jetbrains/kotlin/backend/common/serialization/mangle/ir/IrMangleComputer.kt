/*
 * Copyright 2010-2019 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.common.serialization.mangle.ir

import org.jetbrains.kotlin.backend.common.overrides.isFakeOverrideNeedingDisambiguatedSignature
import org.jetbrains.kotlin.backend.common.serialization.mangle.BaseKotlinMangleComputer
import org.jetbrains.kotlin.backend.common.serialization.mangle.MangleConstant
import org.jetbrains.kotlin.backend.common.serialization.mangle.MangleMode
import org.jetbrains.kotlin.backend.common.serialization.mangle.collectForMangler
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrScriptSymbol
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.IdSignature
import org.jetbrains.kotlin.ir.util.classIdOrFail
import org.jetbrains.kotlin.ir.util.isFacadeClass
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid

/**
 * A mangle computer that generates a mangled name for a Kotlin declaration represented by [IrDeclaration].
 */
open class IrMangleComputer(
    builder: StringBuilder,
    mode: MangleMode,
    protected val compatibleMode: Boolean,
    allowOutOfScopeTypeParameters: Boolean = false,
    useEffectiveTypeVariances: Boolean = false,
) : BaseKotlinMangleComputer<
        /*Declaration=*/IrDeclaration,
        /*Type=*/IrType,
        /*TypeParameter=*/IrTypeParameterSymbol,
        /*ValueParameter=*/IrValueParameter,
        /*TypeParameterContainer=*/IrDeclaration,
        /*FunctionDeclaration=*/IrFunction,
        >(
    builder,
    mode,
    allowOutOfScopeTypeParameters = allowOutOfScopeTypeParameters,
    useEffectiveTypeVariances = useEffectiveTypeVariances
) {

    final override fun getTypeSystemContext() = object : IrTypeSystemContext {
        override val irBuiltIns: IrBuiltIns
            get() = throw UnsupportedOperationException("Builtins are unavailable")
    }

    override fun copy(newMode: MangleMode) = IrMangleComputer(builder, newMode, compatibleMode)

    final override fun IrDeclaration.visitParent() {
        parent.acceptVoid(Visitor())
    }

    final override fun IrDeclaration.visit() {
        acceptVoid(Visitor())
    }

    override fun IrDeclaration.asTypeParameterContainer(): IrDeclaration =
        this

    override fun IrDeclaration.visitParentForFunctionMangling() {
        val declarationParent = parent
        val realParent = if (declarationParent is IrField && declarationParent.origin == IrDeclarationOrigin.DELEGATE)
            declarationParent.parent
        else
            declarationParent
        realParent.acceptVoid(Visitor())
    }

    override fun getContextParameters(function: IrFunction): List<IrValueParameter> =
        function
            .parameters
            .filter { it.kind == IrParameterKind.Context }
            .filterNot { it.isHidden }

    override fun getExtensionReceiverParameter(function: IrFunction): IrValueParameter? =
        function
            .parameters
            .firstOrNull { it.kind == IrParameterKind.ExtensionReceiver }
            ?.takeUnless { it.isHidden }

    override fun getRegularParameters(function: IrFunction): List<IrValueParameter> =
        function
            .parameters
            .filter { it.kind == IrParameterKind.Regular }
            .filterNot { it.isHidden }

    override fun getCompanionExtensionName(function: IrFunction): String? {
        if (function !is IrSimpleFunction) return null
        val symbol = function.companionExtensionClass ?: return null
        return getCompanionExtensionName(symbol)
    }

    private fun getCompanionExtensionName(symbol: IrClassSymbol): String {
        val signature = symbol.signature
        return when {
            symbol.isBound -> symbol.owner.classIdOrFail.asString()
            signature is IdSignature.CommonSignature -> signature.computeName()
            else -> error("Unbound classifier with signature $signature")
        }
    }

    override fun getReturnType(function: IrFunction) = function.returnType

    override fun getTypeParametersWithIndices(function: IrFunction, container: IrDeclaration): List<IndexedValue<IrTypeParameterSymbol>> =
        function.typeParameters.map { IndexedValue(it.index, it.symbol) }

    override fun isUnit(type: IrType) = type.isUnit()

    final override fun getEffectiveParent(typeParameter: IrTypeParameterSymbol): IrDeclaration = typeParameter.owner.run {
        when (val irParent = parent) {
            is IrSimpleFunction -> irParent.correspondingPropertySymbol?.owner ?: irParent
            is IrTypeParametersContainer -> irParent
            else -> error("Unexpected type parameter container ${irParent.render()} for TP ${render()}")
        }
    }

    override fun renderDeclaration(declaration: IrDeclaration) = declaration.render()

    override fun getTypeParameterName(typeParameter: IrTypeParameterSymbol) = typeParameter.owner.name.asString()

    final override fun isVararg(valueParameter: IrValueParameter) = valueParameter.varargElementType != null

    final override fun getValueParameterType(valueParameter: IrValueParameter) = valueParameter.type

    final override fun getIndexOfTypeParameter(typeParameter: IrTypeParameterSymbol, container: IrDeclaration) = typeParameter.owner.index

    final override fun mangleType(type: IrType) {
        when (type) {
            is IrSimpleType if type.errorUnionElements.isNotEmpty() -> {
                builder.appendSignature(MangleConstant.UNION_TYPE.prefix)
                mangleType(type.errorUnionElements.first())
                if (type.errorUnionElements.size == 2) {
                    builder.appendSignature(MangleConstant.UNION_TYPE.separator)
                    mangleType(type.errorUnionElements[1])
                } else if (type.errorUnionElements.size > 2) {
                    type.errorUnionElements.asSequence().drop(1).map(::mangleTypeToString).sorted().forEach { element ->
                        builder.appendSignature(MangleConstant.UNION_TYPE.separator)
                        builder.appendSignature(element)
                    }
                }
                builder.appendSignature(MangleConstant.UNION_TYPE.suffix)
                mangleTypePlatformSpecific(type)
            }
            is IrSimpleType -> {
                when (val classifier = type.classifier) {
                    is IrClassSymbol -> {
                        val signature = classifier.signature
                        when {
                            classifier.isBound -> with(copy(MangleMode.FQNAME)) { classifier.owner.visit() }
                            signature is IdSignature.CommonSignature -> with(copy(MangleMode.SIGNATURE)) {
                                builder.appendSignature(signature.computeName())
                            }
                            else -> error("Unbound classifier with signature $signature inside type ${type.render()}")
                        }
                    }
                    is IrTypeParameterSymbol -> mangleTypeParameterReference(classifier)
                    is IrScriptSymbol -> {}
                }

                mangleTypeArguments(type)

                //TODO
                if (type.isMarkedNullable()) builder.appendSignature(MangleConstant.Q_MARK)

                mangleTypePlatformSpecific(type)
            }
            is IrDynamicType -> builder.appendSignature(MangleConstant.DYNAMIC_MARK)
            is IrErrorType -> builder.appendSignature(MangleConstant.ERROR_MARK)
        }
    }

    private fun mangleTypeToString(type: IrType): String {
        val startOffset = builder.length
        mangleType(type)
        val mangled = builder.substring(startOffset)
        builder.setLength(startOffset)
        return mangled
    }

    private fun IdSignature.CommonSignature.computeName(): String = buildString {
        val packageFqName = packageFqName()
        if (!packageFqName.isRoot) {
            this.append(packageFqName.asString())
            this.append(MangleConstant.FQN_SEPARATOR)
        }
        this.append(declarationFqName)
    }

    private inner class Visitor : IrVisitorVoid() {

        override fun visitElement(element: IrElement) =
            error("unexpected element ${element.render()}")

        override fun visitScript(declaration: IrScript) {
            declaration.visitParent()
        }

        override fun visitClass(declaration: IrClass) {
            typeParameterContainers.add(declaration)

            val className = declaration.name.asString()
            declaration.mangleSimpleDeclaration(className)
        }

        override fun visitPackageFragment(declaration: IrPackageFragment) {
            declaration.packageFqName.let { if (!it.isRoot) builder.appendName(it.asString()) }
        }

        override fun visitProperty(declaration: IrProperty) {
            val accessor = declaration.run { getter ?: setter }
            require(accessor != null || declaration.backingField != null) {
                "Expected at least one accessor or backing field for property ${declaration.render()}"
            }

            typeParameterContainers.add(declaration)
            declaration.visitParent()

            val isStaticProperty = if (accessor != null)
                accessor.let {
                    it.dispatchReceiverParameter == null && declaration.parent !is IrPackageFragment && !declaration.parent.isFacadeClass
                }
            else {
                // Fake override for a Java field
                val backingField = declaration.resolveFakeOverride()?.backingField
                    ?: error("Expected at least one accessor or a backing field for property ${declaration.render()}")
                backingField.isStatic
            }

            if (isStaticProperty) {
                builder.appendSignature(MangleConstant.STATIC_MEMBER_MARK)
            }

            val companionExtensionClass = accessor?.companionExtensionClass
            if (companionExtensionClass != null) {
                builder.appendSignature(MangleConstant.COMPANION_EXTENSION_MARK)
                builder.appendSignature(MangleConstant.EXTENSION_RECEIVER_PREFIX)
                builder.appendSignature(getCompanionExtensionName(companionExtensionClass))
            }

            if (declaration.isFakeOverrideNeedingDisambiguatedSignature) {
                builder.appendSignature(MangleConstant.FAKE_OVERRIDE_DISAMBIGUATING_MARK)
            }

            val contextParameters = accessor?.parameters?.filter { it.kind == IrParameterKind.Context }.orEmpty()
            if (contextParameters.isNotEmpty()) {
                contextParameters.collectForMangler(builder, MangleConstant.VALUE_PARAMETERS) {
                    mangleValueParameter(it)
                }
            }

            accessor?.parameters?.firstOrNull { it.kind == IrParameterKind.ExtensionReceiver }?.let {
                builder.appendSignature(MangleConstant.EXTENSION_RECEIVER_PREFIX)
                mangleValueParameter(it)
            }

            val typeParameters = accessor?.typeParameters ?: emptyList()

            typeParameters.collectForMangler(builder, MangleConstant.TYPE_PARAMETERS) {
                mangleTypeParameter(it.symbol, it.index)
            }

            builder.append(declaration.name.asString())

            if (declaration.isSyntheticForJavaField) {
                builder.append(MangleConstant.JAVA_FIELD_SUFFIX)
            }
        }

        private val IrProperty.isSyntheticForJavaField: Boolean
            get() = origin == IrDeclarationOrigin.IR_EXTERNAL_JAVA_DECLARATION_STUB && getter == null && setter == null

        override fun visitField(declaration: IrField) {
            val prop = declaration.correspondingPropertySymbol
            if (compatibleMode || prop == null) { // act as used to be (KT-48912)
                // test compiler/testData/codegen/box/ir/serializationRegressions/anonFakeOverride.kt
                declaration.mangleSimpleDeclaration(declaration.name.asString())
            } else {
                visitProperty(prop.owner)
            }
        }

        override fun visitEnumEntry(declaration: IrEnumEntry) {
            declaration.mangleSimpleDeclaration(declaration.name.asString())
        }

        override fun visitAnonymousInitializer(declaration: IrAnonymousInitializer) {
            val klass = declaration.parentAsClass
            val anonInitializers = klass.declarations.filterIsInstance<IrAnonymousInitializer>()

            val anonName = buildString {
                append(MangleConstant.ANON_INIT_NAME_PREFIX)
                if (anonInitializers.size > 1) {
                    append(MangleConstant.LOCAL_DECLARATION_INDEX_PREFIX)
                    append(anonInitializers.indexOf(declaration))
                }
            }

            declaration.mangleSimpleDeclaration(anonName)
        }

        override fun visitTypeAlias(declaration: IrTypeAlias) =
            declaration.mangleSimpleDeclaration(declaration.name.asString())

        override fun visitTypeParameter(declaration: IrTypeParameter) {
            getEffectiveParent(declaration.symbol).visit()

            builder.appendSignature(MangleConstant.TYPE_PARAM_INDEX_PREFIX)
            builder.appendSignature(declaration.index)
        }

        override fun visitSimpleFunction(declaration: IrSimpleFunction) {
            val container = declaration.correspondingPropertySymbol?.owner ?: declaration
            val isStatic = declaration.dispatchReceiverParameter == null &&
                    (container.parent !is IrPackageFragment && !container.parent.isFacadeClass)
            declaration.mangleFunction(
                name = declaration.name,
                isConstructor = false,
                isStatic = isStatic,
                container = container,
            )
        }

        override fun visitConstructor(declaration: IrConstructor) {
            declaration.mangleFunction(
                name = declaration.name,
                isConstructor = true,
                isStatic = false,
                container = declaration,
            )
        }
    }
}
