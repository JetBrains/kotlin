/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm

import org.jetbrains.kotlin.backend.common.ScopeWithIr
import org.jetbrains.kotlin.backend.common.descriptors.synthesizedString
import org.jetbrains.kotlin.backend.common.ir.moveBodyTo
import org.jetbrains.kotlin.backend.common.lower.inline.SyntheticAccessorGenerator
import org.jetbrains.kotlin.backend.jvm.ir.*
import org.jetbrains.kotlin.codegen.AsmUtil
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.DescriptorVisibility
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.UNDEFINED_OFFSET
import org.jetbrains.kotlin.ir.builders.declarations.addValueParameter
import org.jetbrains.kotlin.ir.builders.declarations.buildConstructor
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.types.defaultType
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.load.java.JavaDescriptorVisibilities
import org.jetbrains.kotlin.load.java.JvmAbi
import org.jetbrains.kotlin.name.JvmStandardClassIds
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.org.objectweb.asm.Opcodes

class JvmSyntheticAccessorGenerator(context: JvmBackendContext) :
    SyntheticAccessorGenerator<JvmBackendContext, List<ScopeWithIr>>(context) {

    companion object {
        const val SUPER_QUALIFIER_SUFFIX_MARKER = "s"
        const val JVM_DEFAULT_MARKER = "jd"
        const val COMPANION_PROPERTY_MARKER = "cp"
    }

    override fun IrConstructor.makeConstructorAccessor(originForConstructorAccessor: IrDeclarationOrigin): IrConstructor {
        val source = this

        return factory.buildConstructor {
            origin = originForConstructorAccessor
            name = source.name
            visibility = DescriptorVisibilities.PUBLIC
        }.also { accessor ->
            accessor.parent = source.parent

            accessor.copyTypeParametersFrom(source, IrDeclarationOrigin.SYNTHETIC_ACCESSOR)
            accessor.copyValueParametersToStatic(source, IrDeclarationOrigin.SYNTHETIC_ACCESSOR)
            if (source.constructedClass.modality == Modality.SEALED) {
                for (accessorValueParameter in accessor.parameters) {
                    accessorValueParameter.annotations = emptyList()
                }
            }

            accessor.returnType = source.returnType.remapTypeParameters(source, accessor)

            accessor.addValueParameter(
                CONSTRUCTOR_MARKER_PARAMETER_NAME.synthesizedString,
                context.symbols.defaultConstructorMarker.defaultType.makeNullable(),
                IrDeclarationOrigin.DEFAULT_CONSTRUCTOR_MARKER,
            )

            accessor.body = context.irFactory.createBlockBody(
                UNDEFINED_OFFSET, UNDEFINED_OFFSET,
                listOf(createDelegatingConstructorCall(accessor, source.symbol))
            )
        }
    }

    // The static accessor renames the receivers, so it gets the encoded inline class of the receivers of the source
    override fun adjustFunctionAccessor(accessor: IrSimpleFunction, source: IrSimpleFunction) {
        accessor.encodeInlineClassIntoReceiverNames(source, context)
    }

    override fun accessorModality(parent: IrDeclarationParent): Modality =
        if (parent is IrClass && parent.isJvmInterface) Modality.OPEN else Modality.FINAL

    override fun IrDeclarationWithVisibility.accessorParent(
        parent: IrDeclarationParent,
        scopeInfo: List<ScopeWithIr>,
    ): IrDeclarationParent =
        if (parent is IrClass && parent.origin == JvmLoweredDeclarationOrigin.INTERFACE_PRIVATE_FIELDS_CLASS) {
            // For INTERFACE_PRIVATE_FIELDS_CLASS, place the accessor in the parent interface
            parent.parentAsClass
        } else if (visibility == JavaDescriptorVisibilities.PROTECTED_STATIC_VISIBILITY) {
            val classes = scopeInfo.map { it.irElement }.filterIsInstance<IrClass>()
            val companions = classes.mapNotNull(IrClass::companionObject)
            val objectsInScope =
                classes.flatMap { it.declarations.filter(IrDeclaration::isAnonymousObject).filterIsInstance<IrClass>() }
            val candidates = objectsInScope + companions + classes
            candidates.lastOrNull { parent is IrClass && it.isSubclassOf(parent) } ?: classes.last()
        } else {
            parent
        }

    override fun AccessorNameBuilder.buildFunctionName(
        function: IrSimpleFunction,
        superQualifier: IrClassSymbol?,
        scopeInfo: List<ScopeWithIr>
    ) {
        contribute(context.defaultMethodSignatureMapper.mapFunctionName(function))
        contributeFunctionSuffix(function, superQualifier, scopeInfo)
    }

    private fun AccessorNameBuilder.contributeFunctionSuffix(
        function: IrSimpleFunction,
        superQualifier: IrClassSymbol?,
        scopeInfo: List<ScopeWithIr>
    ) {
        val currentClass = scopeInfo.lastOrNull { it.scope.scopeOwnerSymbol is IrClassSymbol }?.irElement as? IrClass
        when {
            currentClass != null &&
                    currentClass.origin == JvmLoweredDeclarationOrigin.DEFAULT_IMPLS &&
                    currentClass.parentAsClass == function.parentAsClass -> {
                // The only function accessors placed on interfaces are for private functions and JvmDefault implementations.
                // The two cannot clash.
                if (!DescriptorVisibilities.isPrivate(function.visibility))
                    contribute(JVM_DEFAULT_MARKER)
            }

            // Accessors for top level functions never need a suffix.
            function.isTopLevel -> Unit

            // Accessor for _s_uper-qualified call
            superQualifier != null -> {
                contribute(SUPER_QUALIFIER_SUFFIX_MARKER + superQualifier.owner.syntheticAccessorToSuperSuffix())
            }

            // Access to protected members that need an accessor must be because they are inherited,
            // hence accessed on a _s_upertype. If what is accessed is static, we can point to different
            // parts of the inheritance hierarchy and need to distinguish with a suffix.
            function.isStatic && function.visibility.isProtected -> {
                contribute(SUPER_QUALIFIER_SUFFIX_MARKER + function.parentAsClass.syntheticAccessorToSuperSuffix())
            }
        }
    }

    override fun AccessorNameBuilder.buildFieldGetterName(field: IrField, superQualifierSymbol: IrClassSymbol?) {
        contribute(JvmAbi.getterName(field.name.asString()))
        contributeFieldAccessorSuffix(field, superQualifierSymbol)
    }

    override fun AccessorNameBuilder.buildFieldSetterName(field: IrField, superQualifierSymbol: IrClassSymbol?) {
        contribute(JvmAbi.setterName(field.name.asString()))
        contributeFieldAccessorSuffix(field, superQualifierSymbol)
    }

    override fun createAccessorMarkerArgument(): IrConst =
        IrConstImpl.constNull(UNDEFINED_OFFSET, UNDEFINED_OFFSET, context.symbols.defaultConstructorMarker.defaultType.makeNullable())

    /**
     * For both _reading_ and _writing_ field accessors, the suffix that includes some of [field]'s important properties.
     */
    private fun AccessorNameBuilder.contributeFieldAccessorSuffix(field: IrField, superQualifierSymbol: IrClassSymbol?) {
        if (field.origin == JvmLoweredDeclarationOrigin.COMPANION_PROPERTY_BACKING_FIELD && !field.parentAsClass.isCompanion) {
            // Special _c_ompanion _p_roperty suffix for accessing companion backing field moved to outer
            contribute(COMPANION_PROPERTY_MARKER)
        } else {
            contribute(PROPERTY_MARKER)

            if (superQualifierSymbol != null) {
                contribute(SUPER_QUALIFIER_SUFFIX_MARKER + superQualifierSymbol.owner.syntheticAccessorToSuperSuffix())
            } else if (field.isStatic && field.visibility.isProtected) {
                // Accesses to static protected fields that need an accessor must be due to being inherited, hence accessed on a
                // _s_upertype. If the field is static, the super class the access is on can be different, and therefore
                // we generate a suffix to distinguish access to field with different receiver types in the super hierarchy.
                contribute(SUPER_QUALIFIER_SUFFIX_MARKER + field.parentAsClass.syntheticAccessorToSuperSuffix())
            }
        }
    }

    private fun IrClass.syntheticAccessorToSuperSuffix(): String =
        // TODO: change this to `fqNameUnsafe.asString().replace(".", "_")` as soon as we're ready to break compatibility with pre-KT-21178 code
        name.asString().hashCode().toString()

    private val DescriptorVisibility.isProtected: Boolean
        get() = AsmUtil.getVisibilityAccessFlag(delegate) == Opcodes.ACC_PROTECTED

    private fun createSyntheticConstructorAccessor(declaration: IrConstructor): IrConstructor =
        declaration.makeConstructorAccessor(JvmLoweredDeclarationOrigin.SYNTHETIC_ACCESSOR_FOR_HIDDEN_CONSTRUCTOR).also { accessor ->
            if (declaration.constructedClass.modality != Modality.SEALED) {
                // There's a special case in the JVM backend for serializing the metadata of hidden
                // constructors - we serialize the descriptor of the original constructor, but the
                // signature of the accessor. We implement this special case in the JVM IR backend by
                // attaching the metadata directly to the accessor. We also have to move all annotations
                // to the accessor. Parameter annotations are already moved by the copyTo method.
                if (declaration.metadata != null) {
                    accessor.metadata = declaration.metadata
                    declaration.metadata = null
                }
                // @JvmExposeBoxed marks the exposed constructor, not the constructor with a marker
                accessor.annotations += declaration.annotations.withoutJvmExposeBoxedAnnotation()
                if (!declaration.isExposedByMakingPublic()) {
                    declaration.annotations = emptyList()
                    declaration.parameters.forEach { it.annotations = emptyList() }
                }
            }
        }

    fun isOrShouldBeHiddenSinceHasMangledParams(constructor: IrConstructor): Boolean {
        if (constructor.hasAnnotation(JvmStandardClassIds.JVM_EXPOSE_BOXED_ANNOTATION_FQ_NAME) &&
            !constructor.isExposedByMakingPublic()
        ) return false
        if (constructor.hiddenConstructorMangledParams != null) return true
        return constructor.isOrShouldBeHiddenDueToOrigin &&
                !DescriptorVisibilities.isPrivate(constructor.visibility) &&
                constructor.constructedClass.valueClassKind !is IrValueClassKind.Inline &&
                (constructor.hasMangledParameters() || constructor.referencesUnionTypes()) &&
                !constructor.hasIntroducedAtAnnotatedParameter() &&
                !constructor.constructedClass.isAnonymousObject &&
                constructor.constructedClass.origin != JvmLoweredDeclarationOrigin.CONTINUATION_CLASS
    }

    // @IntroducedAt already creates default constructor if some parameters are inline classes
    // no need to duplicate it.
    private fun IrConstructor.hasIntroducedAtAnnotatedParameter(): Boolean =
        parameters.any { it.hasAnnotation(StandardClassIds.Annotations.IntroducedAt) }

    // E.g. `class C(x: Int, @IntroducedAt("2") n: NonNegative = NonNegative(0))`, where `NonNegative` is a value class.
    // `C(int, int)` is not hidden (see `isOrShouldBeHiddenSinceHasMangledParams`), so Java could call `new C(1, -5)`
    // and bypass the `init` of `NonNegative`. Callers compiled by 2.5.0 link to `C(int, int)`, so it must remain:
    // it becomes a synthetic accessor, which javac does not resolve, of a private `C(int, int, BoxingConstructorMarker)`.
    // See compiler/testData/codegen/boxJvm/versionOverloads/valueClassConstructor.kt
    fun shouldBecomeAccessorOfConstructorWithBoxingMarker(constructor: IrConstructor): Boolean =
        constructor.isOrShouldBeHiddenDueToOrigin &&
                !DescriptorVisibilities.isPrivate(constructor.visibility) &&
                constructor.constructedClass.valueClassKind !is IrValueClassKind.Inline &&
                constructor.constructedClass.modality != Modality.SEALED &&
                constructor.hasMangledParameters() &&
                constructor.hasIntroducedAtAnnotatedParameter() &&
                !constructor.hasAnnotation(JvmStandardClassIds.JVM_EXPOSE_BOXED_ANNOTATION_FQ_NAME) &&
                !constructor.constructedClass.isAnonymousObject

    fun moveBodyToConstructorWithBoxingMarker(declaration: IrConstructor): IrConstructor =
        context.irFactory.buildConstructor {
            updateFrom(declaration)
            returnType = declaration.returnType
            visibility = DescriptorVisibilities.PRIVATE
            isPrimary = false
        }.also { constructor ->
            constructor.parent = declaration.parent
            constructor.copyParametersFrom(declaration)
            constructor.parameters.forEach { it.annotations = emptyList() }
            constructor.body = declaration.moveBodyTo(constructor)

            val delegatingCall = createDelegatingConstructorCall(declaration, constructor.symbol)
            constructor.addValueParameter(
                "boxing_marker".synthesizedString,
                context.symbols.boxingConstructorMarkerClass.defaultType.makeNullable(),
                IrDeclarationOrigin.DEFAULT_CONSTRUCTOR_MARKER,
            )
            delegatingCall.arguments.add(IrConstImpl.constNull(UNDEFINED_OFFSET, UNDEFINED_OFFSET, context.irBuiltIns.nothingNType))
            declaration.body = context.irFactory.createBlockBody(UNDEFINED_OFFSET, UNDEFINED_OFFSET, listOf(delegatingCall))
            declaration.origin = JvmLoweredDeclarationOrigin.SYNTHETIC_ACCESSOR_FOR_HIDDEN_CONSTRUCTOR
            // Checks its parameters for null like a hidden constructor (KT-53492)
            constructor.hiddenConstructorMangledParams = declaration
        }

    fun isOrShouldBeHiddenAsSealedClassConstructor(constructor: IrConstructor): Boolean {
        if (constructor.hiddenConstructorOfSealedClass != null) return true
        return constructor.isOrShouldBeHiddenDueToOrigin &&
                constructor.visibility != DescriptorVisibilities.PUBLIC &&
                constructor.constructedClass.modality == Modality.SEALED
    }

    private val IrConstructor.isOrShouldBeHiddenDueToOrigin: Boolean
        get() = !(origin == IrDeclarationOrigin.FUNCTION_FOR_DEFAULT_PARAMETER ||
                origin == IrDeclarationOrigin.SYNTHETIC_ACCESSOR ||
                origin == JvmLoweredDeclarationOrigin.SYNTHETIC_ACCESSOR_FOR_HIDDEN_CONSTRUCTOR ||
                origin == IrDeclarationOrigin.IR_EXTERNAL_JAVA_DECLARATION_STUB)

    fun getSyntheticConstructorWithMangledParams(declaration: IrConstructor) =
        declaration.hiddenConstructorMangledParams ?: createSyntheticConstructorAccessor(declaration).also {
            declaration.hiddenConstructorMangledParams = it
        }

    fun getSyntheticConstructorOfSealedClass(declaration: IrConstructor) =
        declaration.hiddenConstructorOfSealedClass ?: createSyntheticConstructorAccessor(declaration).also {
            declaration.hiddenConstructorOfSealedClass = it
        }
}

// If ordinary class constructor accepts boxed inline classes, and none of non-boxed inline classes,
// usually, we generate a private unmangled constructor, and a constructor with a marker to be called from Kotlin code.
// So, when exposing the constructor to Java, we simply make the hidden constructor public.
// Also, we keep the constructor with the marker to preserve binary compatibility.
fun IrConstructor.isExposedByMakingPublic(): Boolean =
    hasAnnotation(JvmStandardClassIds.JVM_EXPOSE_BOXED_ANNOTATION_FQ_NAME) &&
            constructedClass.modality != Modality.SEALED &&
            parameters.filter { it.type.isInlineClassType() }.all { it.type.isBoxedInlineClassType() }
