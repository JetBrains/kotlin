/*
 * Copyright 2010-2019 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.tree.generator

import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.KtSourceFile
import org.jetbrains.kotlin.KtSourceFileLinesMapping
import org.jetbrains.kotlin.contracts.description.EventOccurrencesRange
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.descriptors.Visibility
import org.jetbrains.kotlin.descriptors.annotations.AnnotationUseSiteTarget
import org.jetbrains.kotlin.fir.tree.generator.util.generatedType
import org.jetbrains.kotlin.fir.tree.generator.util.type
import org.jetbrains.kotlin.fir.types.ConeErrorType
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.ConeSimpleKotlinType
import org.jetbrains.kotlin.fir.types.ConeClassLikeTypeImpl
import org.jetbrains.kotlin.generators.tree.TypeKind
import org.jetbrains.kotlin.generators.tree.TypeRef
import org.jetbrains.kotlin.generators.tree.toAnnotation
import org.jetbrains.kotlin.generators.tree.withArgs
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.resolve.ReturnValueStatus
import org.jetbrains.kotlin.types.SmartcastStability
import org.jetbrains.kotlin.types.Variance

val anyType: org.jetbrains.kotlin.generators.tree.ClassRef<org.jetbrains.kotlin.generators.tree.PositionTypeParameterRef> = type<Any>()
val stringType: org.jetbrains.kotlin.generators.tree.ClassRef<org.jetbrains.kotlin.generators.tree.PositionTypeParameterRef> = type<String>()
val sourceElementType: org.jetbrains.kotlin.generators.tree.ClassRef<org.jetbrains.kotlin.generators.tree.PositionTypeParameterRef> = type<KtSourceElement>()
val sourceFileType: org.jetbrains.kotlin.generators.tree.ClassRef<org.jetbrains.kotlin.generators.tree.PositionTypeParameterRef> = type<KtSourceFile>()
val sourceFileLinesMappingType: org.jetbrains.kotlin.generators.tree.ClassRef<org.jetbrains.kotlin.generators.tree.PositionTypeParameterRef> = type<KtSourceFileLinesMapping>()
val jumpTargetType = type("fir", "FirTarget")
val constKindType = type("types", "ConstantValueKind")
val operationType = type("fir.expressions", "FirOperation")
val classKindType: org.jetbrains.kotlin.generators.tree.ClassRef<org.jetbrains.kotlin.generators.tree.PositionTypeParameterRef> = type<ClassKind>()
val eventOccurrencesRangeType: org.jetbrains.kotlin.generators.tree.ClassRef<org.jetbrains.kotlin.generators.tree.PositionTypeParameterRef> = type<EventOccurrencesRange>()
val inlineStatusType = type("fir.declarations", "InlineStatus")
val varianceType: org.jetbrains.kotlin.generators.tree.ClassRef<org.jetbrains.kotlin.generators.tree.PositionTypeParameterRef> = type<Variance>()
val nameType: org.jetbrains.kotlin.generators.tree.ClassRef<org.jetbrains.kotlin.generators.tree.PositionTypeParameterRef> = type<Name>()
val visibilityType: org.jetbrains.kotlin.generators.tree.ClassRef<org.jetbrains.kotlin.generators.tree.PositionTypeParameterRef> = type<Visibility>()
val effectiveVisibilityType = type("descriptors", "EffectiveVisibility")
val modalityType: org.jetbrains.kotlin.generators.tree.ClassRef<org.jetbrains.kotlin.generators.tree.PositionTypeParameterRef> = type<Modality>()
val returnValueStatusType: org.jetbrains.kotlin.generators.tree.ClassRef<org.jetbrains.kotlin.generators.tree.PositionTypeParameterRef> = type<ReturnValueStatus>()
val smartcastStabilityType: org.jetbrains.kotlin.generators.tree.ClassRef<org.jetbrains.kotlin.generators.tree.PositionTypeParameterRef> = type<SmartcastStability>()
val fqNameType: org.jetbrains.kotlin.generators.tree.ClassRef<org.jetbrains.kotlin.generators.tree.PositionTypeParameterRef> = type<FqName>()
val classIdType: org.jetbrains.kotlin.generators.tree.ClassRef<org.jetbrains.kotlin.generators.tree.PositionTypeParameterRef> = type<ClassId>()
val annotationUseSiteTargetType: org.jetbrains.kotlin.generators.tree.ClassRef<org.jetbrains.kotlin.generators.tree.PositionTypeParameterRef> = type<AnnotationUseSiteTarget>()
val operationKindType = type("contracts.description", "LogicOperationKind")
val coneKotlinTypeType: org.jetbrains.kotlin.generators.tree.ClassRef<org.jetbrains.kotlin.generators.tree.PositionTypeParameterRef> = type<ConeKotlinType>()
val coneErrorTypeType: org.jetbrains.kotlin.generators.tree.ClassRef<org.jetbrains.kotlin.generators.tree.PositionTypeParameterRef> = type<ConeErrorType>()
val coneSimpleKotlinTypeType: org.jetbrains.kotlin.generators.tree.ClassRef<org.jetbrains.kotlin.generators.tree.PositionTypeParameterRef> = type<ConeSimpleKotlinType>()
val coneClassLikeTypeImplType: org.jetbrains.kotlin.generators.tree.ClassRef<org.jetbrains.kotlin.generators.tree.PositionTypeParameterRef> = type<ConeClassLikeTypeImpl>()
val standardClassIdsType: org.jetbrains.kotlin.generators.tree.ClassRef<org.jetbrains.kotlin.generators.tree.PositionTypeParameterRef> = type<StandardClassIds>()
val standardTypes = type("fir", "StandardTypes")

val referenceToSimpleExpressionType: org.jetbrains.kotlin.generators.tree.ClassRef<org.jetbrains.kotlin.generators.tree.PositionTypeParameterRef> = generatedType("", "FirExpressionRef")
    .withArgs(FirTree.expression)
val safeCallCheckedSubjectReferenceType: org.jetbrains.kotlin.generators.tree.ClassRef<org.jetbrains.kotlin.generators.tree.PositionTypeParameterRef> = generatedType("", "FirExpressionRef")
    .withArgs(FirTree.checkedSafeCallSubject)

val firModuleDataType = type("fir", "FirModuleData")
val firImplicitTypeWithoutSourceType = generatedType("types.impl", "FirImplicitTypeRefImplWithoutSource")
val firQualifierPartType = type("fir.types", "FirQualifierPart")
val simpleNamedReferenceType = generatedType("references.impl", "FirSimpleNamedReference")
val explicitThisReferenceType = generatedType("references.impl", "FirExplicitThisReference")
val explicitSuperReferenceType = generatedType("references.impl", "FirExplicitSuperReference")
val implicitBooleanTypeRefType = generatedType("types.impl", "FirImplicitBooleanTypeRef")
val implicitNothingTypeRefType = generatedType("types.impl", "FirImplicitNothingTypeRef")
val implicitStringTypeRefType = generatedType("types.impl", "FirImplicitStringTypeRef")
val implicitUnitTypeRefType = generatedType("types.impl", "FirImplicitUnitTypeRef")
val resolvePhaseType = type("fir.declarations", "FirResolvePhase")
val resolveStateType = type("fir.declarations", "FirResolveState")
val propertyBodyResolveStateType = type("fir.declarations", "FirPropertyBodyResolveState")
val stubReferenceType = generatedType("references.impl", "FirStubReference")

val firBasedSymbolType = type("fir.symbols", "FirBasedSymbol")
val firThisOwnerSymbolType = type("fir.symbols.impl", "FirThisOwnerSymbol")
val callableSymbolType = type("fir.symbols.impl", "FirCallableSymbol")
val constructorSymbolType = type("fir.symbols.impl", "FirConstructorSymbol")
val functionSymbolType = type("fir.symbols.impl", "FirFunctionSymbol")
val namedFunctionSymbolType = type("fir.symbols.impl", "FirNamedFunctionSymbol")
val errorFunctionSymbolType = type("fir.symbols.impl", "FirErrorFunctionSymbol")
val anonymousFunctionSymbolType = type("fir.symbols.impl", "FirAnonymousFunctionSymbol")
val variableSymbolType = type("fir.symbols.impl", "FirVariableSymbol")
val valueParameterSymbolType = type("fir.symbols.impl", "FirValueParameterSymbol")
val receiverParameterSymbolType = type("fir.symbols.impl", "FirReceiverParameterSymbol")
val fieldSymbolType = type("fir.symbols.impl", "FirFieldSymbol")
val propertySymbolType = type("fir.symbols.impl", "FirPropertySymbol")
val errorPropertySymbolType = type("fir.symbols.impl", "FirErrorPropertySymbol")
val propertyAccessorSymbolType = type("fir.symbols.impl", "FirPropertyAccessorSymbol")
val backingFieldSymbolType = type("fir.symbols.impl", "FirBackingFieldSymbol")
val delegateFieldSymbolType = type("fir.symbols.impl", "FirDelegateFieldSymbol")
val classSymbolType = type("fir.symbols.impl", "FirClassSymbol")
val classLikeSymbolType: org.jetbrains.kotlin.generators.tree.ClassRef<org.jetbrains.kotlin.generators.tree.PositionTypeParameterRef> = type("fir.symbols.impl", "FirClassLikeSymbol").withArgs(TypeRef.Star)
val typeAliasSymbolType = type("fir.symbols.impl", "FirTypeAliasSymbol")
val regularClassSymbolType = type("fir.symbols.impl", "FirRegularClassSymbol")
val anonymousObjectSymbolType = type("fir.symbols.impl", "FirAnonymousObjectSymbol")
val enumEntrySymbolType = type("fir.symbols.impl", "FirEnumEntrySymbol")
val typeParameterSymbolType = type("fir.symbols.impl", "FirTypeParameterSymbol")
val anonymousInitializerSymbolType = type("fir.symbols.impl", "FirAnonymousInitializerSymbol")
val danglingModifierSymbolType = type("fir.symbols.impl", "FirDanglingModifierSymbol")
val fileSymbolType = type("fir.symbols.impl", "FirFileSymbol")
val scriptSymbolType = type("fir.symbols.impl", "FirScriptSymbol")
val replSnippetSymbolType = type("fir.symbols.impl", "FirReplSnippetSymbol")
val codeFragmentSymbolType = type("fir.symbols.impl", "FirCodeFragmentSymbol")
val emptyArgumentListType = type("fir.expressions", "FirEmptyArgumentList")
val firScopeProviderType = type("fir.scopes", "FirScopeProvider")

val pureAbstractElementType = generatedType("FirPureAbstractElement")
val coneContractElementType = type("fir.contracts.description", "ConeContractDescriptionElement")
val coneEffectDeclarationType = type("fir.contracts.description", "ConeEffectDeclaration")
val coneDiagnosticType = generatedType("diagnostics", "ConeDiagnostic", kind = TypeKind.Interface)
val coneUnreportedDuplicateDiagnosticType = generatedType("diagnostics", "ConeUnreportedDuplicateDiagnostic")

val firImplementationDetailType: org.jetbrains.kotlin.generators.tree.PrintableAnnotation = generatedType("FirImplementationDetail").toAnnotation()
val declarationOriginType = generatedType("declarations", "FirDeclarationOrigin")
val declarationAttributesType = generatedType("declarations", "FirDeclarationAttributes")
val valueParameterKindType = generatedType("declarations", "FirValueParameterKind")

val dfaType = generatedType("", "DfaType")

val exhaustivenessStatusType = generatedType("expressions", "ExhaustivenessStatus")

val callableReferenceMappedArgumentsType = type("fir.resolve.calls", "CallableReferenceMappedArguments")

val functionCallOrigin = type("fir.expressions", "FirFunctionCallOrigin")
val resolvedSymbolOrigin = type("fir.resolve", "FirResolvedSymbolOrigin")

val resolvedCallableDeclarationStatusImplType = type("fir.declarations.impl", "FirResolvedCallableDeclarationStatusImpl")

val deprecationsProviderType = type("fir.declarations", "DeprecationsProvider")
val unresolvedDeprecationsProviderType = type("fir.declarations", "UnresolvedDeprecationProvider")
val emptyAnnotationArgumentMappingType = type("fir.expressions.impl", "FirEmptyAnnotationArgumentMapping")

val firPropertySymbolType = type("fir.symbols.impl", "FirPropertySymbol")
val errorTypeRefImplType = type("fir.types.impl", "FirErrorTypeRefImpl")

val annotationResolvePhaseType = generatedType("expressions", "FirAnnotationResolvePhase")

val typeRefMarkerType = type("mpp", "TypeRefMarker")

val firVisitorType = generatedType("visitors", "FirVisitor")
val firVisitorVoidType = generatedType("visitors", "FirVisitorVoid")
val firDefaultVisitorType = generatedType("visitors", "FirDefaultVisitor")
val firDefaultVisitorVoidType = generatedType("visitors", "FirDefaultVisitorVoid")
val firTransformerType = generatedType("visitors", "FirTransformer")

val resolveStateAccessAnnotation: org.jetbrains.kotlin.generators.tree.PrintableAnnotation = type("fir.declarations", "ResolveStateAccess", kind = TypeKind.Class).toAnnotation()
val directDeclarationsAccessAnnotation: org.jetbrains.kotlin.generators.tree.PrintableAnnotation = type("fir.declarations", "DirectDeclarationsAccess", kind = TypeKind.Class).toAnnotation()
val unresolvedExpressionTypeAccessAnnotation: org.jetbrains.kotlin.generators.tree.PrintableAnnotation = type("fir.expressions", "UnresolvedExpressionTypeAccess", kind = TypeKind.Class).toAnnotation()
val rawFirApi: org.jetbrains.kotlin.generators.tree.PrintableAnnotation = type("fir.expressions", "RawFirApi", kind = TypeKind.Class).toAnnotation()
val firBuilderDslAnnotation: org.jetbrains.kotlin.generators.tree.PrintableAnnotation = type("fir.builder", "FirBuilderDsl", kind = TypeKind.Class).toAnnotation()
val firIdeOnlyAnnotation: org.jetbrains.kotlin.generators.tree.PrintableAnnotation = type("fir", "FirIdeOnly", kind = TypeKind.Class).toAnnotation()
val firResolvedArgumentListType = type("fir.expressions.impl", "FirResolvedArgumentList", kind = TypeKind.Class)

val toSymbolUtilityFunction = type("fir.types", "toLookupTag")

val inaccessibleReceiverKindType = type("fir.expressions", "InaccessibleReceiverKind")
val functionConversionKindType = generatedType("expressions", "FirFunctionConversionKind")
val safeCallKind = generatedType("expressions", "FirSafeCallKind")
