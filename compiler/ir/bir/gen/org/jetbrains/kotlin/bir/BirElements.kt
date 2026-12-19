/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

// This file was generated automatically. See compiler/ir/ir.tree/tree-generator/ReadMe.md.
// DO NOT MODIFY IT MANUALLY.

@file:Suppress("UNCHECKED_CAST", "DuplicatedCode", "unused", "RedundantNullableReturnType")

package org.jetbrains.kotlin.bir

interface BirElement : BirNode {
    var startOffset: kotlin.Int
    var endOffset: kotlin.Int
}

interface BirStatement : BirElement {
}

interface BirDeclaration : BirStatement, BirSymbolOwner, BirMutableAnnotationContainer {
    var origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
    var parent: BirDeclarationParent
}

abstract class BirDeclarationBase : BirDeclarationSupport(), BirDeclaration {
}

interface BirDeclarationParent : BirElement {
}

interface BirDeclarationWithVisibility : BirDeclaration {
    var visibility: org.jetbrains.kotlin.descriptors.DescriptorVisibility
}

interface BirDeclarationWithName : BirDeclaration {
    var name: org.jetbrains.kotlin.name.Name
}

interface BirPossiblyExternalDeclaration : BirDeclarationWithName {
    var isExternal: kotlin.Boolean
}

interface BirSymbolOwner : BirElement, BirSymbol {
    val symbol: BirSymbol get() = this
    override val owner: BirSymbolOwner get() = this
}

interface BirMetadataSourceOwner : BirElement {
    var metadata: org.jetbrains.kotlin.ir.declarations.MetadataSource?
}

interface BirOverridableMember : BirDeclaration, BirDeclarationWithVisibility, BirDeclarationWithName, BirSymbolOwner {
    var modality: org.jetbrains.kotlin.descriptors.Modality
}

interface BirOverridableDeclaration<S : BirSymbol> : BirOverridableMember {
    override val symbol: S
    var isFakeOverride: kotlin.Boolean
    var overriddenSymbols: List<S>
}

interface BirMemberWithContainerSource : BirDeclarationWithName {
    val containerSource: org.jetbrains.kotlin.serialization.deserialization.descriptors.DeserializedContainerSource?
}

interface BirValueDeclaration : BirDeclarationWithName, BirSymbolOwner, BirValueSymbol {
    override val symbol: BirValueSymbol get() = this
    override val owner: BirValueDeclaration get() = this
    var type: org.jetbrains.kotlin.ir.types.IrType
}

abstract class BirValueParameter : BirDeclarationBase(), BirValueDeclaration, BirValueParameterSymbol {
    abstract var kind: org.jetbrains.kotlin.ir.declarations.IrParameterKind
    abstract var isAssignable: kotlin.Boolean
    override val symbol: BirValueParameterSymbol get() = this
    override val owner: BirValueParameter get() = this
    abstract var varargElementType: org.jetbrains.kotlin.ir.types.IrType?
    abstract var isCrossinline: kotlin.Boolean
    abstract var isNoinline: kotlin.Boolean
    abstract var isHidden: kotlin.Boolean
    abstract var defaultValue: BirExpressionBody?
}

abstract class BirClass : BirDeclarationBase(), BirPossiblyExternalDeclaration, BirDeclarationWithVisibility, BirTypeParametersContainer, BirDeclarationContainer, BirMetadataSourceOwner, BirClassSymbol {
    override val symbol: BirClassSymbol get() = this
    override val owner: BirClass get() = this
    abstract var kind: org.jetbrains.kotlin.descriptors.ClassKind
    abstract var modality: org.jetbrains.kotlin.descriptors.Modality
    abstract var isCompanion: kotlin.Boolean
    abstract var isInner: kotlin.Boolean
    abstract var isData: kotlin.Boolean
    abstract var isValue: kotlin.Boolean
    abstract var isExpect: kotlin.Boolean
    abstract var isFun: kotlin.Boolean
    abstract var isError: kotlin.Boolean
    abstract var hasEnumEntries: kotlin.Boolean
    abstract val source: org.jetbrains.kotlin.descriptors.SourceElement
    abstract var superTypes: List<org.jetbrains.kotlin.ir.types.IrType>
    abstract var thisReceiver: BirValueParameter?
    abstract var valueClassRepresentation: org.jetbrains.kotlin.descriptors.ValueClassRepresentation<org.jetbrains.kotlin.ir.types.IrSimpleType>?
    abstract var sealedSubclasses: List<BirClassSymbol>
}

interface BirMutableAnnotationContainer : BirElement, org.jetbrains.kotlin.ir.declarations.IrAnnotationContainer {
    override var annotations: List<org.jetbrains.kotlin.ir.expressions.IrAnnotation>
}

abstract class BirAnonymousInitializer : BirDeclarationBase(), BirAnonymousInitializerSymbol {
    override val symbol: BirAnonymousInitializerSymbol get() = this
    override val owner: BirAnonymousInitializer get() = this
    abstract var isStatic: kotlin.Boolean
    abstract var body: BirBlockBody
}

interface BirDeclarationContainer : BirDeclarationParent {
    val declarations: MutableList<BirDeclaration>
}

interface BirTypeParametersContainer : BirDeclaration, BirDeclarationParent {
    var typeParameters: List<BirTypeParameter>
}

abstract class BirTypeParameter : BirDeclarationBase(), BirDeclarationWithName, BirTypeParameterSymbol {
    override val symbol: BirTypeParameterSymbol get() = this
    override val owner: BirTypeParameter get() = this
    abstract var variance: org.jetbrains.kotlin.types.Variance
    abstract var index: kotlin.Int
    abstract var isReified: kotlin.Boolean
    abstract var superTypes: List<org.jetbrains.kotlin.ir.types.IrType>
}

interface BirReturnTarget : BirSymbolOwner, BirReturnTargetSymbol {
    override val symbol: BirReturnTargetSymbol get() = this
    override val owner: BirReturnTarget get() = this
}

abstract class BirFunction : BirDeclarationBase(), BirPossiblyExternalDeclaration, BirDeclarationWithVisibility, BirTypeParametersContainer, BirSymbolOwner, BirDeclarationParent, BirReturnTarget, BirMemberWithContainerSource, BirMetadataSourceOwner, BirFunctionSymbol {
    override val symbol: BirFunctionSymbol get() = this
    override val owner: BirFunction get() = this
    abstract var isInline: kotlin.Boolean
    abstract var isExpect: kotlin.Boolean
    abstract var returnType: org.jetbrains.kotlin.ir.types.IrType
    abstract var body: BirBody?
    abstract var parameters: List<BirValueParameter>
}

abstract class BirConstructor : BirFunction(), BirConstructorSymbol {
    override val symbol: BirConstructorSymbol get() = this
    override val owner: BirConstructor get() = this
    abstract var isPrimary: kotlin.Boolean
}

abstract class BirEnumEntry : BirDeclarationBase(), BirDeclarationWithName, BirEnumEntrySymbol {
    override val symbol: BirEnumEntrySymbol get() = this
    override val owner: BirEnumEntry get() = this
    abstract var initializerExpression: BirExpressionBody?
    abstract var correspondingClass: BirClass?
}

abstract class BirField : BirDeclarationBase(), BirPossiblyExternalDeclaration, BirDeclarationWithVisibility, BirDeclarationParent, BirMetadataSourceOwner, BirFieldSymbol {
    override val symbol: BirFieldSymbol get() = this
    override val owner: BirField get() = this
    abstract var type: org.jetbrains.kotlin.ir.types.IrType
    abstract var isFinal: kotlin.Boolean
    abstract var isStatic: kotlin.Boolean
    abstract var initializer: BirExpressionBody?
    abstract var correspondingPropertySymbol: BirPropertySymbol?
}

abstract class BirLocalDelegatedProperty : BirDeclarationBase(), BirDeclarationWithName, BirSymbolOwner, BirMetadataSourceOwner, BirLocalDelegatedPropertySymbol {
    override val symbol: BirLocalDelegatedPropertySymbol get() = this
    override val owner: BirLocalDelegatedProperty get() = this
    abstract var type: org.jetbrains.kotlin.ir.types.IrType
    abstract var isVar: kotlin.Boolean
    abstract var delegate: BirVariable?
    abstract var getter: BirSimpleFunction
    abstract var setter: BirSimpleFunction?
}

abstract class BirProperty : BirDeclarationBase(), BirPossiblyExternalDeclaration, BirOverridableDeclaration<BirPropertySymbol>, BirMetadataSourceOwner, BirMemberWithContainerSource, BirPropertySymbol {
    override val symbol: BirPropertySymbol get() = this
    override val owner: BirProperty get() = this
    abstract override var overriddenSymbols: List<BirPropertySymbol>
    abstract var isVar: kotlin.Boolean
    abstract var isConst: kotlin.Boolean
    abstract var isLateinit: kotlin.Boolean
    abstract var isDelegated: kotlin.Boolean
    abstract var isExpect: kotlin.Boolean
    abstract var backingField: BirField?
    abstract var getter: BirSimpleFunction?
    abstract var setter: BirSimpleFunction?
}

abstract class BirSimpleFunction : BirFunction(), BirOverridableDeclaration<BirSimpleFunctionSymbol>, BirSimpleFunctionSymbol {
    override val symbol: BirSimpleFunctionSymbol get() = this
    override val owner: BirSimpleFunction get() = this
    abstract override var overriddenSymbols: List<BirSimpleFunctionSymbol>
    abstract var isTailrec: kotlin.Boolean
    abstract var isSuspend: kotlin.Boolean
    abstract var isOperator: kotlin.Boolean
    abstract var isInfix: kotlin.Boolean
    abstract var correspondingPropertySymbol: BirPropertySymbol?
    abstract var companionExtensionClass: BirClassSymbol?
}

abstract class BirTypeAlias : BirDeclarationBase(), BirDeclarationWithName, BirDeclarationWithVisibility, BirTypeParametersContainer, BirMetadataSourceOwner, BirTypeAliasSymbol {
    override val symbol: BirTypeAliasSymbol get() = this
    override val owner: BirTypeAlias get() = this
    abstract var isActual: kotlin.Boolean
    abstract var expandedType: org.jetbrains.kotlin.ir.types.IrType
}

abstract class BirVariable : BirDeclarationBase(), BirValueDeclaration, BirVariableSymbol {
    override val symbol: BirVariableSymbol get() = this
    override val owner: BirVariable get() = this
    abstract var isVar: kotlin.Boolean
    abstract var isConst: kotlin.Boolean
    abstract var isLateinit: kotlin.Boolean
    abstract var initializer: BirExpression?
}

abstract class BirPackageFragment : BirElementBase(), BirDeclarationContainer, BirSymbolOwner, BirPackageFragmentSymbol {
    override val symbol: BirPackageFragmentSymbol get() = this
    override val owner: BirPackageFragment get() = this
    abstract var packageFqName: org.jetbrains.kotlin.name.FqName
}

abstract class BirExternalPackageFragment : BirPackageFragment(), BirExternalPackageFragmentSymbol {
    override val symbol: BirExternalPackageFragmentSymbol get() = this
    override val owner: BirExternalPackageFragment get() = this
}

abstract class BirFile : BirPackageFragment(), BirMutableAnnotationContainer, BirMetadataSourceOwner, BirFileSymbol {
    override val symbol: BirFileSymbol get() = this
    override val owner: BirFile get() = this
    abstract var fileEntry: org.jetbrains.kotlin.ir.IrFileEntry
}

abstract class BirExpression : BirElementBase(), BirStatement, BirVarargElement {
    abstract var type: org.jetbrains.kotlin.ir.types.IrType
}

interface BirStatementContainer : BirElement {
    val statements: MutableList<BirStatement>
}

abstract class BirBody : BirElementBase(), BirElement {
}

abstract class BirExpressionBody : BirBody() {
    abstract var expression: BirExpression
}

abstract class BirBlockBody : BirBody(), BirStatementContainer {
}

abstract class BirDeclarationReference : BirExpression() {
    abstract val symbol: BirSymbol
}

abstract class BirMemberAccessExpression<S : BirSymbol> : BirDeclarationReference() {
    abstract override val symbol: S
    abstract var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin?
    abstract val arguments: MutableList<BirExpression?>
    abstract val typeArguments: MutableList<org.jetbrains.kotlin.ir.types.IrType?>
}

abstract class BirFunctionAccessExpression : BirMemberAccessExpression<BirFunctionSymbol>() {
}

abstract class BirConstructorCall : BirFunctionAccessExpression() {
    abstract override var symbol: BirConstructorSymbol
    abstract var source: org.jetbrains.kotlin.descriptors.SourceElement
    abstract var constructorTypeArgumentsCount: kotlin.Int
}

abstract class BirAnnotation : BirConstructorCall() {
    abstract override var symbol: BirConstructorSymbol
}

abstract class BirGetSingletonValue : BirDeclarationReference() {
}

abstract class BirGetObjectValue : BirGetSingletonValue() {
    abstract override var symbol: BirClassSymbol
}

abstract class BirGetEnumValue : BirGetSingletonValue() {
    abstract override var symbol: BirEnumEntrySymbol
}

abstract class BirRawFunctionReference : BirDeclarationReference() {
    abstract override var symbol: BirFunctionSymbol
}

abstract class BirContainerExpression : BirExpression(), BirStatementContainer {
    abstract var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin?
}

abstract class BirBlock : BirContainerExpression() {
}

abstract class BirComposite : BirContainerExpression() {
}

abstract class BirReturnableBlock : BirBlock(), BirSymbolOwner, BirReturnTarget, BirReturnableBlockSymbol {
    override val symbol: BirReturnableBlockSymbol get() = this
    override val owner: BirReturnableBlock get() = this
}

abstract class BirInlinedFunctionBlock : BirBlock() {
    abstract var inlinedFunctionStartOffset: kotlin.Int
    abstract var inlinedFunctionEndOffset: kotlin.Int
    abstract var inlinedFunctionSymbol: BirFunctionSymbol?
    abstract var inlinedFunctionFileEntry: org.jetbrains.kotlin.ir.IrFileEntry
}

abstract class BirSyntheticBody : BirBody() {
    abstract var kind: org.jetbrains.kotlin.ir.expressions.IrSyntheticBodyKind
}

abstract class BirBreakContinue : BirExpression() {
    abstract var loop: BirLoop
    abstract var label: kotlin.String?
}

abstract class BirBreak : BirBreakContinue() {
}

abstract class BirContinue : BirBreakContinue() {
}

abstract class BirCall : BirFunctionAccessExpression() {
    abstract override var symbol: BirSimpleFunctionSymbol
    abstract var superQualifierSymbol: BirClassSymbol?
}

abstract class BirCallableReference<S : BirSymbol> : BirMemberAccessExpression<S>() {
    abstract override var symbol: S
}

abstract class BirFunctionReference : BirCallableReference<BirFunctionSymbol>() {
    abstract var reflectionTarget: BirFunctionSymbol?
}

abstract class BirPropertyReference : BirCallableReference<BirPropertySymbol>() {
    abstract var field: BirFieldSymbol?
    abstract var getter: BirSimpleFunctionSymbol?
    abstract var setter: BirSimpleFunctionSymbol?
}

abstract class BirLocalDelegatedPropertyReference : BirCallableReference<BirLocalDelegatedPropertySymbol>() {
    abstract var delegate: BirVariableSymbol
    abstract var getter: BirSimpleFunctionSymbol
    abstract var setter: BirSimpleFunctionSymbol?
}

abstract class BirRichCallableReference<S : BirSymbol> : BirExpression() {
    abstract var reflectionTargetSymbol: S?
    abstract val boundValues: MutableList<BirExpression>
    abstract var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin?
}

abstract class BirRichFunctionReference : BirRichCallableReference<BirFunctionSymbol>() {
    abstract var overriddenFunctionSymbol: BirSimpleFunctionSymbol
    abstract var invokeFunction: BirSimpleFunction
    abstract var hasUnitConversion: kotlin.Boolean
    abstract var hasSuspendConversion: kotlin.Boolean
    abstract var hasVarargConversion: kotlin.Boolean
    abstract var isRestrictedSuspension: kotlin.Boolean
}

abstract class BirRichPropertyReference : BirRichCallableReference<BirDeclarationWithAccessorsSymbol>() {
    abstract var getterFunction: BirSimpleFunction
    abstract var setterFunction: BirSimpleFunction?
}

abstract class BirClassReference : BirDeclarationReference() {
    abstract override var symbol: BirClassifierSymbol
    abstract var classType: org.jetbrains.kotlin.ir.types.IrType
}

abstract class BirConst : BirExpression() {
    abstract val kind: org.jetbrains.kotlin.ir.expressions.IrConstKind
    abstract val value: kotlin.Any?
}

abstract class BirConstantValue : BirExpression() {
}

abstract class BirConstantPrimitive : BirConstantValue() {
    abstract var value: BirConst
}

abstract class BirConstantObject : BirConstantValue() {
    abstract var constructor: BirConstructorSymbol
    abstract val valueArguments: MutableList<BirConstantValue>
    abstract val typeArguments: MutableList<org.jetbrains.kotlin.ir.types.IrType>
}

abstract class BirConstantArray : BirConstantValue() {
    abstract val elements: MutableList<BirConstantValue>
}

abstract class BirDelegatingConstructorCall : BirFunctionAccessExpression() {
    abstract override var symbol: BirConstructorSymbol
}

abstract class BirDynamicExpression : BirExpression() {
}

abstract class BirDynamicOperatorExpression : BirDynamicExpression() {
    abstract var operator: org.jetbrains.kotlin.ir.expressions.IrDynamicOperator
    abstract var receiver: BirExpression
    abstract val arguments: MutableList<BirExpression>
}

abstract class BirDynamicMemberExpression : BirDynamicExpression() {
    abstract var memberName: kotlin.String
    abstract var receiver: BirExpression
}

abstract class BirEnumConstructorCall : BirFunctionAccessExpression() {
    abstract override var symbol: BirConstructorSymbol
}

abstract class BirErrorExpression : BirExpression() {
    abstract var description: kotlin.String
}

abstract class BirErrorCallExpression : BirErrorExpression() {
    abstract var explicitReceiver: BirExpression?
    abstract val arguments: MutableList<BirExpression>
}

abstract class BirFieldAccessExpression : BirDeclarationReference() {
    abstract override var symbol: BirFieldSymbol
    abstract var superQualifierSymbol: BirClassSymbol?
    abstract var receiver: BirExpression?
    abstract var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin?
}

abstract class BirGetField : BirFieldAccessExpression() {
}

abstract class BirSetField : BirFieldAccessExpression() {
    abstract var value: BirExpression
}

abstract class BirFunctionExpression : BirExpression() {
    abstract var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
    abstract var function: BirSimpleFunction
}

abstract class BirGetClass : BirExpression() {
    abstract var argument: BirExpression
}

abstract class BirInstanceInitializerCall : BirExpression() {
    abstract var classSymbol: BirClassSymbol
}

abstract class BirLoop : BirExpression() {
    abstract var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin?
    abstract var body: BirExpression?
    abstract var condition: BirExpression
    abstract var label: kotlin.String?
}

abstract class BirWhileLoop : BirLoop() {
}

abstract class BirDoWhileLoop : BirLoop() {
}

abstract class BirReturn : BirExpression() {
    abstract var value: BirExpression
    abstract var returnTargetSymbol: BirReturnTargetSymbol
}

abstract class BirStringConcatenation : BirExpression() {
    abstract val arguments: MutableList<BirExpression>
}

abstract class BirSuspensionPoint : BirExpression() {
    abstract var suspensionPointIdParameter: BirVariable
    abstract var result: BirExpression
    abstract var resumeResult: BirExpression
}

abstract class BirSuspendableExpression : BirExpression() {
    abstract var suspensionPointId: BirExpression
    abstract var result: BirExpression
}

abstract class BirThrow : BirExpression() {
    abstract var value: BirExpression
}

abstract class BirTry : BirExpression() {
    abstract var tryResult: BirExpression
    abstract val catches: MutableList<BirCatch>
    abstract var finallyExpression: BirExpression?
}

abstract class BirCatch : BirElementBase(), BirElement {
    abstract var catchParameter: BirVariable
    abstract var result: BirExpression
    abstract var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin?
}

abstract class BirTypeOperatorCall : BirExpression() {
    abstract var operator: org.jetbrains.kotlin.ir.expressions.IrTypeOperator
    abstract var argument: BirExpression
    abstract var typeOperand: org.jetbrains.kotlin.ir.types.IrType
}

abstract class BirValueAccessExpression : BirDeclarationReference() {
    abstract override var symbol: BirValueSymbol
    abstract var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin?
}

abstract class BirGetValue : BirValueAccessExpression() {
}

abstract class BirSetValue : BirValueAccessExpression() {
    abstract var value: BirExpression
}

interface BirVarargElement : BirElement {
}

abstract class BirVararg : BirExpression() {
    abstract var varargElementType: org.jetbrains.kotlin.ir.types.IrType
    abstract val elements: MutableList<BirVarargElement>
}

abstract class BirSpreadElement : BirElementBase(), BirVarargElement {
    abstract var expression: BirExpression
}

abstract class BirWhen : BirExpression() {
    abstract var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin?
    abstract val branches: MutableList<BirBranch>
}

abstract class BirBranch : BirElementBase(), BirElement {
    abstract var condition: BirExpression
    abstract var result: BirExpression
}

abstract class BirElseBranch : BirBranch() {
}

