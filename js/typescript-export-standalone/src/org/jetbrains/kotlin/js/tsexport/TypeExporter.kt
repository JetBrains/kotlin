/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(KaExperimentalApi::class)

package org.jetbrains.kotlin.js.tsexport

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.projectStructure.KaLibraryModule
import org.jetbrains.kotlin.analysis.api.renderer.render
import org.jetbrains.kotlin.analysis.api.symbols.*
import org.jetbrains.kotlin.analysis.api.types.*
import org.jetbrains.kotlin.ir.backend.js.checkers.JsKlibErrors
import org.jetbrains.kotlin.ir.backend.js.tsexport.ExportedParameter
import org.jetbrains.kotlin.ir.backend.js.tsexport.ExportedType
import org.jetbrains.kotlin.ir.backend.js.tsexport.ExportedType.*
import org.jetbrains.kotlin.ir.backend.js.tsexport.ExportedType.Array
import org.jetbrains.kotlin.ir.backend.js.tsexport.ExportedType.Function
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.SpecialNames
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.types.Variance
import org.jetbrains.kotlin.utils.addToStdlib.butIf
import org.jetbrains.kotlin.utils.addToStdlib.foldMap
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.contract

internal class TypeExporter(
    private val context: TypeScriptExportContext,
    private val scope: TypeParameterScope,
    private val transitivelyExportedClasses: MutableSet<KaClassLikeSymbol>?,
    private val superTypeApproximator: SuperTypeApproximator?,
) {
    /**
     * Memoize already processed types during recursive traversal of a type to avoid stack overflow on self-referential types,
     * like type parameters whose upper bound references the type parameter itself.
     * Note that despite what is said in [KaType]'s KDoc, it's fine to use a hash map here.
     * We don't need semantic equality, structural equality is enough, because types cannot be infinite structurally while being
     * finite semantically.
     */
    private val currentlyProcessedTypes = hashSetOf<KaType>()

    private val config: TypeScriptExportConfig
        get() = context.config

    private val anyOrUnknown: ExportedType
        get() = if (config.useUnknownInsteadAny) Primitive.Unknown else Primitive.Any

    context(_: KaSession)
    internal fun exportType(type: KaType, inlineClassesShouldBeUnboxed: Boolean = false): ExportedType {
        val abbreviation = type.abbreviation
        val typeToProcess = when (val symbol = abbreviation?.symbol) {
            is KaTypeAliasSymbol if symbol.isEffectivelyExported(config) -> abbreviation
            else -> type
        }

        return exportTypeOrAlias(typeToProcess, inlineClassesShouldBeUnboxed)
    }


    context(_: KaSession)
    private fun exportTypeOrAlias(type: KaType, inlineClassesShouldBeUnboxed: Boolean): ExportedType {
        if (type is KaDynamicType || type in currentlyProcessedTypes)
            return anyOrUnknown

        if (type !is KaClassType && type !is KaTypeParameterType)
            @OptIn(KaExperimentalApi::class)
            return ErrorType("Unsupported type ${type.render(position = Variance.INVARIANT)}")

        currentlyProcessedTypes.add(type)

        val isMarkedNullable = type.isMarkedNullable
        val nonNullType = type.withNullability(isMarkedNullable = false)

        val exportedType = exportSimpleNonNullableType(nonNullType, inlineClassesShouldBeUnboxed && !isMarkedNullable)

        return exportedType.withNullability(isMarkedNullable)
            .also { currentlyProcessedTypes.remove(type) }
    }

    context(_: KaSession)
    internal fun exportSpecializedArrayWithElementType(type: KaType): ExportedType = with(type) {
        when {
            isMarkedNullable -> Array(exportType(type))
            classId == KaStandardTypeClassIds.BYTE -> Primitive.ByteArray
            classId == KaStandardTypeClassIds.SHORT -> Primitive.ShortArray
            classId == KaStandardTypeClassIds.INT -> Primitive.IntArray
            classId == KaStandardTypeClassIds.FLOAT -> Primitive.FloatArray
            classId == KaStandardTypeClassIds.DOUBLE -> Primitive.DoubleArray
            classId == KaStandardTypeClassIds.LONG -> if (config.compileLongAsBigInt) Primitive.LongArray else ErrorType("LongArray")
            classId == KaStandardTypeClassIds.BOOLEAN -> ErrorType("BooleanArray")
            classId == KaStandardTypeClassIds.CHAR -> ErrorType("CharArray")
            else -> Array(exportType(type))
        }
    }

    context(_: KaSession)
    private fun exportSimpleNonNullableType(type: KaType, inlineClassesShouldBeUnboxed: Boolean): ExportedType {
        if (type.classId == KaStandardTypeClassIds.BOOLEAN)
            return Primitive.Boolean
        if (type.classId == KaStandardTypeClassIds.LONG || type.classId == StandardClassIds.ULong)
            return if (config.compileLongAsBigInt) Primitive.BigInt else {
                context.report(JsKlibErrors.JS_LONG_EXPORT_ERROR)
                ErrorType("Long")
            }
        if (type.classId in KaStandardTypeClassIds.PRIMITIVES && type.classId != KaStandardTypeClassIds.CHAR)
            return Primitive.Number
        if (type.classId == KaStandardTypeClassIds.STRING)
            return Primitive.String
        if (type.classId == KaStandardTypeClassIds.ANY)
            return anyOrUnknown
        if (type.classId == KaStandardTypeClassIds.UNIT)
            return Primitive.Unit
        if (type.classId == KaStandardTypeClassIds.NOTHING)
            return Primitive.Nothing
        type.arrayElementType?.let {
            return if (type.classId == StandardClassIds.Array) {
                Array(exportType(it))
            } else {
                exportSpecializedArrayWithElementType(it)
            }
        }
        if (type.classId == StandardClassIds.Throwable)
            return Primitive.Throwable
        if (isNonReflectFunctionType(type)) {
            return if (type.isSuspend && !config.exportableSuspendLambdas) {
                ErrorType("Suspend functions are not supported")
            } else {
                if (type.isSuspend && !config.compileSuspendAsJsGenerator) {
                    context.report(JsKlibErrors.JS_SUSPEND_LAMBDA_EXPORT_ERROR)
                }
                Function(
                    parameters = buildList {
                        type.contextParameterTypes.mapTo(this) {
                            ExportedParameter(
                                name = null,
                                type = exportType(it),
                            )
                        }
                        type.receiverType?.let {
                            add(
                                ExportedParameter(
                                    name = SpecialNames.THIS.asString(),
                                    type = exportType(it),
                                )
                            )
                        }
                        type.parameters.mapTo(this) {
                            ExportedParameter(
                                name = it.name?.asString(),
                                type = exportType(it.type),
                            )
                        }
                    },
                    returnType = exportType(type.returnType).butIf(type.isSuspend) {
                        ClassType(name = FqName("Promise"), arguments = listOf(it))
                    },
                )
            }
        }
        if (type is KaTypeParameterType) {
            return scope[type.symbol]?.let(ExportedType::TypeParameterRef)
                ?: error("Type parameter ${type.symbol.render()} is not in scope")
        }
        if (type is KaClassType) {
            return exportClassType(type, inlineClassesShouldBeUnboxed)
        }
        error("type must be either KaClassType or KaTypeParameterType. Actual type: ${type.javaClass.name}")
    }

    @OptIn(ExperimentalContracts::class)
    context(_: KaSession)
    private fun isNonReflectFunctionType(type: KaType): Boolean {
        contract {
            returns(true) implies (type is KaFunctionType)
        }

        if (type !is KaFunctionType) return false
        val functionTypeFamily = type.functionTypeFamily
        return functionTypeFamily != builtinFunctionTypeFamilies.kFunction &&
                functionTypeFamily != builtinFunctionTypeFamilies.kSuspendFunction
    }

    context(_: KaSession)
    private fun exportClassType(type: KaClassType, inlineClassesShouldBeUnboxed: Boolean): ExportedType {
        val symbol = type.symbol
        val isExplicitlyExported = symbol.isEffectivelyExported(config)
        val isJsImplicitExport = symbol.isJsImplicitExport()
        if (isJsImplicitExport && !isExplicitlyExported) {
            transitivelyExportedClasses?.add(symbol)
        }
        val isExported = isJsImplicitExport || isExplicitlyExported
        return when (symbol) {
            is KaNamedClassSymbol -> {
                if (inlineClassesShouldBeUnboxed && symbol.isInline) {
                    val underlyingType = symbol.inlineClassUnderlyingType

                    if (underlyingType != null) {
                        val substitutedType = buildSubstitutor {
                            for ([i, tp] in symbol.typeParameters.withIndex()) {
                                type.typeArguments[i].type?.let {
                                    substitution(tp, it)
                                }
                            }
                        }.substitute(underlyingType)

                        return exportType(substitutedType, (underlyingType.symbol as? KaNamedClassSymbol)?.isInline == true)
                    }
                }

                val isImplicitlyExported = !isExported && !symbol.isExternal
                val isNonExportedExternal = symbol.isExternal && !isExported
                val name = symbol
                    .getExportedFqName(shouldIncludePackage = !isNonExportedExternal && config.generateNamespacesForPackages, config)

                if (isExported && !symbol.isExternal) collectImport(symbol, name)

                val exportedSupertype = if (isImplicitlyExported && superTypeApproximator != null) {
                    val transitiveExportedTypes = superTypeApproximator.collectSuperTypesTransitiveHierarchyFor(type)
                    if (transitiveExportedTypes.isEmpty()) {
                        anyOrUnknown
                    } else {
                        transitiveExportedTypes.foldMap({ exportType(it) }, ExportedType::IntersectionType)
                    }
                } else {
                    anyOrUnknown
                }

                val classType = ClassType(
                    name = name,
                    arguments = exportAllTypeArguments(type),
                    classId = symbol.classId,
                )

                when (symbol.classKind) {
                    KaClassKind.OBJECT, KaClassKind.COMPANION_OBJECT -> TypeOf(classType)
                    KaClassKind.CLASS, KaClassKind.ANNOTATION_CLASS, KaClassKind.ENUM_CLASS, KaClassKind.INTERFACE -> classType
                    KaClassKind.ANONYMOUS_OBJECT -> ErrorType("Anonymous objects are not supported")
                }.withImplicitlyExported(isImplicitlyExported, exportedSupertype)
            }
            is KaTypeAliasSymbol -> {
                if (isExported) {
                    val name = symbol.getExportedFqName(shouldIncludePackage = config.generateNamespacesForPackages, config)
                    collectImport(symbol, name)
                    ClassType(
                        name = name,
                        arguments = exportAllTypeArguments(type),
                        classId = symbol.classId,
                    )
                } else {
                    // Non-exported aliases (e.g. @JsExport.Ignore, private) keep being expanded to their underlying type.
                    exportType(type.fullyExpandedType)
                }
            }
            is KaAnonymousObjectSymbol -> ErrorType("Anonymous objects are not supported")
        }
    }

    context(_: KaSession)
    private fun collectImport(symbol: KaClassLikeSymbol, name: FqName) {
        val module = symbol.containingModule as? KaLibraryModule ?: return
        val fileKey = symbol.fileArtifactKey() ?: return
        context.imports.addImport(
            name.pathSegments().first().asString(), module, fileKey
        )
    }

    context(_: KaSession)
    private fun exportAllTypeArguments(type: KaClassType): List<ExportedType> = buildList {
        for (qualifier in type.qualifiers.asReversed()) {
            qualifier.typeArguments.mapTo(this) { exportTypeArgument(it) }
        }
    }

    @OptIn(KaExperimentalApi::class)
    context(_: KaSession)
    fun exportTypeArgument(typeArgument: KaTypeProjection): ExportedType = when (typeArgument) {
        is KaTypeArgumentWithVariance -> exportType(typeArgument.type)
        is KaStarTypeProjection -> Primitive.Any // We keep `any` as the supertype; otherwise, the code won’t compile when the upper bound is something other than Any.
    }
}
