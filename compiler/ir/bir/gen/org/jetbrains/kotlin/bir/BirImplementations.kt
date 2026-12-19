/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

// This file was generated automatically. See compiler/ir/ir.tree/tree-generator/ReadMe.md.
// DO NOT MODIFY IT MANUALLY.

@file:Suppress("UNCHECKED_CAST", "DuplicatedCode", "unused", "RedundantNullableReturnType")

package org.jetbrains.kotlin.bir

class BirValueParameterImpl : BirValueParameter() {
    override val kindId: Int get() = 0
    override var annotations: List<org.jetbrains.kotlin.ir.expressions.IrAnnotation> = emptyList()
        set(value) { field = value; changed() }
    private var _origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin? = null
    override var origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
        get() = _origin!!
        set(value) { _origin = value; changed() }
    private var _name: org.jetbrains.kotlin.name.Name? = null
    override var name: org.jetbrains.kotlin.name.Name
        get() = _name!!
        set(value) { _name = value; changed() }
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    private var _kind: org.jetbrains.kotlin.ir.declarations.IrParameterKind? = null
    override var kind: org.jetbrains.kotlin.ir.declarations.IrParameterKind
        get() = _kind!!
        set(value) { _kind = value; changed() }
    override var isAssignable: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var varargElementType: org.jetbrains.kotlin.ir.types.IrType? = null
        set(value) { field = value; changed() }
    override var isCrossinline: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var isNoinline: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var isHidden: kotlin.Boolean = false
        set(value) { field = value; changed() }
    @JvmField var _defaultValue: BirExpressionBody? = null
    override var defaultValue: BirExpressionBody?
        get() = _defaultValue
        set(value) { val old = _defaultValue; _defaultValue = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _defaultValue?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_defaultValue === old) { defaultValue = new as BirExpressionBody?; return true }
        return false
    }
}

class BirClassImpl : BirClass() {
    override val kindId: Int get() = 1
    override var annotations: List<org.jetbrains.kotlin.ir.expressions.IrAnnotation> = emptyList()
        set(value) { field = value; changed() }
    private var _origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin? = null
    override var origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
        get() = _origin!!
        set(value) { _origin = value; changed() }
    private var _name: org.jetbrains.kotlin.name.Name? = null
    override var name: org.jetbrains.kotlin.name.Name
        get() = _name!!
        set(value) { _name = value; changed() }
    override var isExternal: kotlin.Boolean = false
        set(value) { field = value; changed() }
    private var _visibility: org.jetbrains.kotlin.descriptors.DescriptorVisibility? = null
    override var visibility: org.jetbrains.kotlin.descriptors.DescriptorVisibility
        get() = _visibility!!
        set(value) { _visibility = value; changed() }
    @JvmField val _typeParameters: BirChildList<BirTypeParameter> = BirChildList(this)
    override var typeParameters: List<BirTypeParameter>
        get() = _typeParameters
        set(value) { _typeParameters.assign(value) }
    @JvmField val _declarations: BirChildList<BirDeclaration> = BirChildList(this)
    override val declarations: MutableList<BirDeclaration> get() = _declarations
    override var metadata: org.jetbrains.kotlin.ir.declarations.MetadataSource? = null
        set(value) { field = value; changed() }
    private var _kind: org.jetbrains.kotlin.descriptors.ClassKind? = null
    override var kind: org.jetbrains.kotlin.descriptors.ClassKind
        get() = _kind!!
        set(value) { _kind = value; changed() }
    private var _modality: org.jetbrains.kotlin.descriptors.Modality? = null
    override var modality: org.jetbrains.kotlin.descriptors.Modality
        get() = _modality!!
        set(value) { _modality = value; changed() }
    override var isCompanion: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var isInner: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var isData: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var isValue: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var isExpect: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var isFun: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var isError: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var hasEnumEntries: kotlin.Boolean = false
        set(value) { field = value; changed() }
    private var _source: org.jetbrains.kotlin.descriptors.SourceElement? = null
    override var source: org.jetbrains.kotlin.descriptors.SourceElement
        get() = _source!!
        set(value) { _source = value; changed() }
    override var superTypes: List<org.jetbrains.kotlin.ir.types.IrType> = emptyList()
        set(value) { field = value; changed() }
    @JvmField var _thisReceiver: BirValueParameter? = null
    override var thisReceiver: BirValueParameter?
        get() = _thisReceiver
        set(value) { val old = _thisReceiver; _thisReceiver = value; childReplaced(old, value) }
    override var valueClassRepresentation: org.jetbrains.kotlin.descriptors.ValueClassRepresentation<org.jetbrains.kotlin.ir.types.IrSimpleType>? = null
        set(value) { field = value; changed() }
    override var sealedSubclasses: List<BirClassSymbol> = emptyList()
        set(value) { field = value; changed() }
    override fun acceptChildren(visitor: BirVisitor) {
        _typeParameters.acceptEach(visitor)
        _declarations.acceptEach(visitor)
        _thisReceiver?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_typeParameters.replace(old, new)) return true
        if (_declarations.replace(old, new)) return true
        if (_thisReceiver === old) { thisReceiver = new as BirValueParameter?; return true }
        return false
    }
}

class BirAnonymousInitializerImpl : BirAnonymousInitializer() {
    override val kindId: Int get() = 2
    override var annotations: List<org.jetbrains.kotlin.ir.expressions.IrAnnotation> = emptyList()
        set(value) { field = value; changed() }
    private var _origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin? = null
    override var origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
        get() = _origin!!
        set(value) { _origin = value; changed() }
    override var isStatic: kotlin.Boolean = false
        set(value) { field = value; changed() }
    @JvmField var _body: BirBlockBody? = null
    override var body: BirBlockBody
        get() = _body!!
        set(value) { val old = _body; _body = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _body?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_body === old) { body = new as BirBlockBody; return true }
        return false
    }
}

class BirTypeParameterImpl : BirTypeParameter() {
    override val kindId: Int get() = 3
    override var annotations: List<org.jetbrains.kotlin.ir.expressions.IrAnnotation> = emptyList()
        set(value) { field = value; changed() }
    private var _origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin? = null
    override var origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
        get() = _origin!!
        set(value) { _origin = value; changed() }
    private var _name: org.jetbrains.kotlin.name.Name? = null
    override var name: org.jetbrains.kotlin.name.Name
        get() = _name!!
        set(value) { _name = value; changed() }
    private var _variance: org.jetbrains.kotlin.types.Variance? = null
    override var variance: org.jetbrains.kotlin.types.Variance
        get() = _variance!!
        set(value) { _variance = value; changed() }
    override var index: kotlin.Int = 0
        set(value) { field = value; changed() }
    override var isReified: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var superTypes: List<org.jetbrains.kotlin.ir.types.IrType> = emptyList()
        set(value) { field = value; changed() }
}

class BirConstructorImpl : BirConstructor() {
    override val kindId: Int get() = 4
    override var annotations: List<org.jetbrains.kotlin.ir.expressions.IrAnnotation> = emptyList()
        set(value) { field = value; changed() }
    private var _origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin? = null
    override var origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
        get() = _origin!!
        set(value) { _origin = value; changed() }
    private var _name: org.jetbrains.kotlin.name.Name? = null
    override var name: org.jetbrains.kotlin.name.Name
        get() = _name!!
        set(value) { _name = value; changed() }
    override var isExternal: kotlin.Boolean = false
        set(value) { field = value; changed() }
    private var _visibility: org.jetbrains.kotlin.descriptors.DescriptorVisibility? = null
    override var visibility: org.jetbrains.kotlin.descriptors.DescriptorVisibility
        get() = _visibility!!
        set(value) { _visibility = value; changed() }
    @JvmField val _typeParameters: BirChildList<BirTypeParameter> = BirChildList(this)
    override var typeParameters: List<BirTypeParameter>
        get() = _typeParameters
        set(value) { _typeParameters.assign(value) }
    override var containerSource: org.jetbrains.kotlin.serialization.deserialization.descriptors.DeserializedContainerSource? = null
        set(value) { field = value; changed() }
    override var metadata: org.jetbrains.kotlin.ir.declarations.MetadataSource? = null
        set(value) { field = value; changed() }
    override var isInline: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var isExpect: kotlin.Boolean = false
        set(value) { field = value; changed() }
    private var _returnType: org.jetbrains.kotlin.ir.types.IrType? = null
    override var returnType: org.jetbrains.kotlin.ir.types.IrType
        get() = _returnType!!
        set(value) { _returnType = value; changed() }
    @JvmField val _parameters: BirChildList<BirValueParameter> = BirChildList(this)
    override var parameters: List<BirValueParameter>
        get() = _parameters
        set(value) { _parameters.assign(value) }
    override var isPrimary: kotlin.Boolean = false
        set(value) { field = value; changed() }
    @JvmField var _body: BirBody? = null
    override var body: BirBody?
        get() = _body
        set(value) { val old = _body; _body = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _typeParameters.acceptEach(visitor)
        _parameters.acceptEach(visitor)
        _body?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_typeParameters.replace(old, new)) return true
        if (_parameters.replace(old, new)) return true
        if (_body === old) { body = new as BirBody?; return true }
        return false
    }
}

class BirEnumEntryImpl : BirEnumEntry() {
    override val kindId: Int get() = 5
    override var annotations: List<org.jetbrains.kotlin.ir.expressions.IrAnnotation> = emptyList()
        set(value) { field = value; changed() }
    private var _origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin? = null
    override var origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
        get() = _origin!!
        set(value) { _origin = value; changed() }
    private var _name: org.jetbrains.kotlin.name.Name? = null
    override var name: org.jetbrains.kotlin.name.Name
        get() = _name!!
        set(value) { _name = value; changed() }
    @JvmField var _initializerExpression: BirExpressionBody? = null
    override var initializerExpression: BirExpressionBody?
        get() = _initializerExpression
        set(value) { val old = _initializerExpression; _initializerExpression = value; childReplaced(old, value) }
    @JvmField var _correspondingClass: BirClass? = null
    override var correspondingClass: BirClass?
        get() = _correspondingClass
        set(value) { val old = _correspondingClass; _correspondingClass = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _initializerExpression?.let { visitor.visitElement(it as BirElementBase) }
        _correspondingClass?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_initializerExpression === old) { initializerExpression = new as BirExpressionBody?; return true }
        if (_correspondingClass === old) { correspondingClass = new as BirClass?; return true }
        return false
    }
}

class BirFieldImpl : BirField() {
    override val kindId: Int get() = 6
    override var annotations: List<org.jetbrains.kotlin.ir.expressions.IrAnnotation> = emptyList()
        set(value) { field = value; changed() }
    private var _origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin? = null
    override var origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
        get() = _origin!!
        set(value) { _origin = value; changed() }
    private var _name: org.jetbrains.kotlin.name.Name? = null
    override var name: org.jetbrains.kotlin.name.Name
        get() = _name!!
        set(value) { _name = value; changed() }
    override var isExternal: kotlin.Boolean = false
        set(value) { field = value; changed() }
    private var _visibility: org.jetbrains.kotlin.descriptors.DescriptorVisibility? = null
    override var visibility: org.jetbrains.kotlin.descriptors.DescriptorVisibility
        get() = _visibility!!
        set(value) { _visibility = value; changed() }
    override var metadata: org.jetbrains.kotlin.ir.declarations.MetadataSource? = null
        set(value) { field = value; changed() }
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    override var isFinal: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var isStatic: kotlin.Boolean = false
        set(value) { field = value; changed() }
    @JvmField var _initializer: BirExpressionBody? = null
    override var initializer: BirExpressionBody?
        get() = _initializer
        set(value) { val old = _initializer; _initializer = value; childReplaced(old, value) }
    @JvmField var _correspondingPropertySymbol: BirPropertySymbol? = null
    override var correspondingPropertySymbol: BirPropertySymbol?
        get() = _correspondingPropertySymbol
        set(value) { val old = _correspondingPropertySymbol; _correspondingPropertySymbol = value; referenceChanged(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _initializer?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_initializer === old) { initializer = new as BirExpressionBody?; return true }
        return false
    }
    override fun acceptReferences(visitor: BirReferenceVisitor) {
        _correspondingPropertySymbol?.let { visitor.visitReference(this, it) }
    }
}

class BirLocalDelegatedPropertyImpl : BirLocalDelegatedProperty() {
    override val kindId: Int get() = 7
    override var annotations: List<org.jetbrains.kotlin.ir.expressions.IrAnnotation> = emptyList()
        set(value) { field = value; changed() }
    private var _origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin? = null
    override var origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
        get() = _origin!!
        set(value) { _origin = value; changed() }
    private var _name: org.jetbrains.kotlin.name.Name? = null
    override var name: org.jetbrains.kotlin.name.Name
        get() = _name!!
        set(value) { _name = value; changed() }
    override var metadata: org.jetbrains.kotlin.ir.declarations.MetadataSource? = null
        set(value) { field = value; changed() }
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    override var isVar: kotlin.Boolean = false
        set(value) { field = value; changed() }
    @JvmField var _delegate: BirVariable? = null
    override var delegate: BirVariable?
        get() = _delegate
        set(value) { val old = _delegate; _delegate = value; childReplaced(old, value) }
    @JvmField var _getter: BirSimpleFunction? = null
    override var getter: BirSimpleFunction
        get() = _getter!!
        set(value) { val old = _getter; _getter = value; childReplaced(old, value) }
    @JvmField var _setter: BirSimpleFunction? = null
    override var setter: BirSimpleFunction?
        get() = _setter
        set(value) { val old = _setter; _setter = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _delegate?.let { visitor.visitElement(it as BirElementBase) }
        _getter?.let { visitor.visitElement(it as BirElementBase) }
        _setter?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_delegate === old) { delegate = new as BirVariable?; return true }
        if (_getter === old) { getter = new as BirSimpleFunction; return true }
        if (_setter === old) { setter = new as BirSimpleFunction?; return true }
        return false
    }
}

class BirPropertyImpl : BirProperty() {
    override val kindId: Int get() = 8
    override var annotations: List<org.jetbrains.kotlin.ir.expressions.IrAnnotation> = emptyList()
        set(value) { field = value; changed() }
    private var _origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin? = null
    override var origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
        get() = _origin!!
        set(value) { _origin = value; changed() }
    private var _name: org.jetbrains.kotlin.name.Name? = null
    override var name: org.jetbrains.kotlin.name.Name
        get() = _name!!
        set(value) { _name = value; changed() }
    override var isExternal: kotlin.Boolean = false
        set(value) { field = value; changed() }
    private var _visibility: org.jetbrains.kotlin.descriptors.DescriptorVisibility? = null
    override var visibility: org.jetbrains.kotlin.descriptors.DescriptorVisibility
        get() = _visibility!!
        set(value) { _visibility = value; changed() }
    private var _modality: org.jetbrains.kotlin.descriptors.Modality? = null
    override var modality: org.jetbrains.kotlin.descriptors.Modality
        get() = _modality!!
        set(value) { _modality = value; changed() }
    override var isFakeOverride: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var metadata: org.jetbrains.kotlin.ir.declarations.MetadataSource? = null
        set(value) { field = value; changed() }
    override var containerSource: org.jetbrains.kotlin.serialization.deserialization.descriptors.DeserializedContainerSource? = null
        set(value) { field = value; changed() }
    override var overriddenSymbols: List<BirPropertySymbol> = emptyList()
        set(value) { field = value; changed() }
    override var isVar: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var isConst: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var isLateinit: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var isDelegated: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var isExpect: kotlin.Boolean = false
        set(value) { field = value; changed() }
    @JvmField var _backingField: BirField? = null
    override var backingField: BirField?
        get() = _backingField
        set(value) { val old = _backingField; _backingField = value; childReplaced(old, value) }
    @JvmField var _getter: BirSimpleFunction? = null
    override var getter: BirSimpleFunction?
        get() = _getter
        set(value) { val old = _getter; _getter = value; childReplaced(old, value) }
    @JvmField var _setter: BirSimpleFunction? = null
    override var setter: BirSimpleFunction?
        get() = _setter
        set(value) { val old = _setter; _setter = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _backingField?.let { visitor.visitElement(it as BirElementBase) }
        _getter?.let { visitor.visitElement(it as BirElementBase) }
        _setter?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_backingField === old) { backingField = new as BirField?; return true }
        if (_getter === old) { getter = new as BirSimpleFunction?; return true }
        if (_setter === old) { setter = new as BirSimpleFunction?; return true }
        return false
    }
}

class BirFunctionImpl : BirSimpleFunction() {
    override val kindId: Int get() = 9
    override var annotations: List<org.jetbrains.kotlin.ir.expressions.IrAnnotation> = emptyList()
        set(value) { field = value; changed() }
    private var _origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin? = null
    override var origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
        get() = _origin!!
        set(value) { _origin = value; changed() }
    private var _name: org.jetbrains.kotlin.name.Name? = null
    override var name: org.jetbrains.kotlin.name.Name
        get() = _name!!
        set(value) { _name = value; changed() }
    override var isExternal: kotlin.Boolean = false
        set(value) { field = value; changed() }
    private var _visibility: org.jetbrains.kotlin.descriptors.DescriptorVisibility? = null
    override var visibility: org.jetbrains.kotlin.descriptors.DescriptorVisibility
        get() = _visibility!!
        set(value) { _visibility = value; changed() }
    @JvmField val _typeParameters: BirChildList<BirTypeParameter> = BirChildList(this)
    override var typeParameters: List<BirTypeParameter>
        get() = _typeParameters
        set(value) { _typeParameters.assign(value) }
    override var containerSource: org.jetbrains.kotlin.serialization.deserialization.descriptors.DeserializedContainerSource? = null
        set(value) { field = value; changed() }
    override var metadata: org.jetbrains.kotlin.ir.declarations.MetadataSource? = null
        set(value) { field = value; changed() }
    override var isInline: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var isExpect: kotlin.Boolean = false
        set(value) { field = value; changed() }
    private var _returnType: org.jetbrains.kotlin.ir.types.IrType? = null
    override var returnType: org.jetbrains.kotlin.ir.types.IrType
        get() = _returnType!!
        set(value) { _returnType = value; changed() }
    @JvmField val _parameters: BirChildList<BirValueParameter> = BirChildList(this)
    override var parameters: List<BirValueParameter>
        get() = _parameters
        set(value) { _parameters.assign(value) }
    private var _modality: org.jetbrains.kotlin.descriptors.Modality? = null
    override var modality: org.jetbrains.kotlin.descriptors.Modality
        get() = _modality!!
        set(value) { _modality = value; changed() }
    override var isFakeOverride: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var overriddenSymbols: List<BirSimpleFunctionSymbol> = emptyList()
        set(value) { field = value; changed() }
    override var isTailrec: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var isSuspend: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var isOperator: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var isInfix: kotlin.Boolean = false
        set(value) { field = value; changed() }
    @JvmField var _correspondingPropertySymbol: BirPropertySymbol? = null
    override var correspondingPropertySymbol: BirPropertySymbol?
        get() = _correspondingPropertySymbol
        set(value) { val old = _correspondingPropertySymbol; _correspondingPropertySymbol = value; referenceChanged(old, value) }
    @JvmField var _companionExtensionClass: BirClassSymbol? = null
    override var companionExtensionClass: BirClassSymbol?
        get() = _companionExtensionClass
        set(value) { val old = _companionExtensionClass; _companionExtensionClass = value; referenceChanged(old, value) }
    @JvmField var _body: BirBody? = null
    override var body: BirBody?
        get() = _body
        set(value) { val old = _body; _body = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _typeParameters.acceptEach(visitor)
        _parameters.acceptEach(visitor)
        _body?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_typeParameters.replace(old, new)) return true
        if (_parameters.replace(old, new)) return true
        if (_body === old) { body = new as BirBody?; return true }
        return false
    }
    override fun acceptReferences(visitor: BirReferenceVisitor) {
        _correspondingPropertySymbol?.let { visitor.visitReference(this, it) }
        _companionExtensionClass?.let { visitor.visitReference(this, it) }
    }
}

class BirTypeAliasImpl : BirTypeAlias() {
    override val kindId: Int get() = 10
    override var annotations: List<org.jetbrains.kotlin.ir.expressions.IrAnnotation> = emptyList()
        set(value) { field = value; changed() }
    private var _origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin? = null
    override var origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
        get() = _origin!!
        set(value) { _origin = value; changed() }
    private var _name: org.jetbrains.kotlin.name.Name? = null
    override var name: org.jetbrains.kotlin.name.Name
        get() = _name!!
        set(value) { _name = value; changed() }
    private var _visibility: org.jetbrains.kotlin.descriptors.DescriptorVisibility? = null
    override var visibility: org.jetbrains.kotlin.descriptors.DescriptorVisibility
        get() = _visibility!!
        set(value) { _visibility = value; changed() }
    @JvmField val _typeParameters: BirChildList<BirTypeParameter> = BirChildList(this)
    override var typeParameters: List<BirTypeParameter>
        get() = _typeParameters
        set(value) { _typeParameters.assign(value) }
    override var metadata: org.jetbrains.kotlin.ir.declarations.MetadataSource? = null
        set(value) { field = value; changed() }
    override var isActual: kotlin.Boolean = false
        set(value) { field = value; changed() }
    private var _expandedType: org.jetbrains.kotlin.ir.types.IrType? = null
    override var expandedType: org.jetbrains.kotlin.ir.types.IrType
        get() = _expandedType!!
        set(value) { _expandedType = value; changed() }
    override fun acceptChildren(visitor: BirVisitor) {
        _typeParameters.acceptEach(visitor)
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_typeParameters.replace(old, new)) return true
        return false
    }
}

class BirVariableImpl : BirVariable() {
    override val kindId: Int get() = 11
    override var annotations: List<org.jetbrains.kotlin.ir.expressions.IrAnnotation> = emptyList()
        set(value) { field = value; changed() }
    private var _origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin? = null
    override var origin: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
        get() = _origin!!
        set(value) { _origin = value; changed() }
    private var _name: org.jetbrains.kotlin.name.Name? = null
    override var name: org.jetbrains.kotlin.name.Name
        get() = _name!!
        set(value) { _name = value; changed() }
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    override var isVar: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var isConst: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var isLateinit: kotlin.Boolean = false
        set(value) { field = value; changed() }
    @JvmField var _initializer: BirExpression? = null
    override var initializer: BirExpression?
        get() = _initializer
        set(value) { val old = _initializer; _initializer = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _initializer?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_initializer === old) { initializer = new as BirExpression?; return true }
        return false
    }
}

class BirExternalPackageFragmentImpl : BirExternalPackageFragment() {
    override val kindId: Int get() = 12
    @JvmField val _declarations: BirChildList<BirDeclaration> = BirChildList(this)
    override val declarations: MutableList<BirDeclaration> get() = _declarations
    private var _packageFqName: org.jetbrains.kotlin.name.FqName? = null
    override var packageFqName: org.jetbrains.kotlin.name.FqName
        get() = _packageFqName!!
        set(value) { _packageFqName = value; changed() }
    override fun acceptChildren(visitor: BirVisitor) {
        _declarations.acceptEach(visitor)
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_declarations.replace(old, new)) return true
        return false
    }
}

class BirFileImpl : BirFile() {
    override val kindId: Int get() = 13
    @JvmField val _declarations: BirChildList<BirDeclaration> = BirChildList(this)
    override val declarations: MutableList<BirDeclaration> get() = _declarations
    private var _packageFqName: org.jetbrains.kotlin.name.FqName? = null
    override var packageFqName: org.jetbrains.kotlin.name.FqName
        get() = _packageFqName!!
        set(value) { _packageFqName = value; changed() }
    override var annotations: List<org.jetbrains.kotlin.ir.expressions.IrAnnotation> = emptyList()
        set(value) { field = value; changed() }
    override var metadata: org.jetbrains.kotlin.ir.declarations.MetadataSource? = null
        set(value) { field = value; changed() }
    private var _fileEntry: org.jetbrains.kotlin.ir.IrFileEntry? = null
    override var fileEntry: org.jetbrains.kotlin.ir.IrFileEntry
        get() = _fileEntry!!
        set(value) { _fileEntry = value; changed() }
    override fun acceptChildren(visitor: BirVisitor) {
        _declarations.acceptEach(visitor)
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_declarations.replace(old, new)) return true
        return false
    }
}

class BirExpressionBodyImpl : BirExpressionBody() {
    override val kindId: Int get() = 14
    @JvmField var _expression: BirExpression? = null
    override var expression: BirExpression
        get() = _expression!!
        set(value) { val old = _expression; _expression = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _expression?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_expression === old) { expression = new as BirExpression; return true }
        return false
    }
}

class BirBlockBodyImpl : BirBlockBody() {
    override val kindId: Int get() = 15
    @JvmField val _statements: BirChildList<BirStatement> = BirChildList(this)
    override val statements: MutableList<BirStatement> get() = _statements
    override fun acceptChildren(visitor: BirVisitor) {
        _statements.acceptEach(visitor)
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_statements.replace(old, new)) return true
        return false
    }
}

class BirConstructorCallImpl : BirConstructorCall() {
    override val kindId: Int get() = 16
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    override var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin? = null
        set(value) { field = value; changed() }
    @JvmField val _arguments: BirChildList<BirExpression?> = BirChildList(this)
    override val arguments: MutableList<BirExpression?> get() = _arguments
    @JvmField var _typeArguments: BirDataList<org.jetbrains.kotlin.ir.types.IrType?>? = null
    override val typeArguments: MutableList<org.jetbrains.kotlin.ir.types.IrType?> get() = _typeArguments ?: BirDataList<org.jetbrains.kotlin.ir.types.IrType?>(this).also { _typeArguments = it }
    @JvmField var _symbol: BirConstructorSymbol? = null
    override var symbol: BirConstructorSymbol
        get() = _symbol!!
        set(value) { val old = _symbol; _symbol = value; referenceChanged(old, value) }
    private var _source: org.jetbrains.kotlin.descriptors.SourceElement? = null
    override var source: org.jetbrains.kotlin.descriptors.SourceElement
        get() = _source!!
        set(value) { _source = value; changed() }
    override var constructorTypeArgumentsCount: kotlin.Int = 0
        set(value) { field = value; changed() }
    override fun acceptChildren(visitor: BirVisitor) {
        _arguments.acceptEach(visitor)
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_arguments.replace(old, new)) return true
        return false
    }
    override fun acceptReferences(visitor: BirReferenceVisitor) {
        _symbol?.let { visitor.visitReference(this, it) }
    }
}

class BirAnnotationImpl : BirAnnotation() {
    override val kindId: Int get() = 17
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    override var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin? = null
        set(value) { field = value; changed() }
    @JvmField val _arguments: BirChildList<BirExpression?> = BirChildList(this)
    override val arguments: MutableList<BirExpression?> get() = _arguments
    @JvmField var _typeArguments: BirDataList<org.jetbrains.kotlin.ir.types.IrType?>? = null
    override val typeArguments: MutableList<org.jetbrains.kotlin.ir.types.IrType?> get() = _typeArguments ?: BirDataList<org.jetbrains.kotlin.ir.types.IrType?>(this).also { _typeArguments = it }
    private var _source: org.jetbrains.kotlin.descriptors.SourceElement? = null
    override var source: org.jetbrains.kotlin.descriptors.SourceElement
        get() = _source!!
        set(value) { _source = value; changed() }
    override var constructorTypeArgumentsCount: kotlin.Int = 0
        set(value) { field = value; changed() }
    @JvmField var _symbol: BirConstructorSymbol? = null
    override var symbol: BirConstructorSymbol
        get() = _symbol!!
        set(value) { val old = _symbol; _symbol = value; referenceChanged(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _arguments.acceptEach(visitor)
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_arguments.replace(old, new)) return true
        return false
    }
    override fun acceptReferences(visitor: BirReferenceVisitor) {
        _symbol?.let { visitor.visitReference(this, it) }
    }
}

class BirGetObjectValueImpl : BirGetObjectValue() {
    override val kindId: Int get() = 18
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField var _symbol: BirClassSymbol? = null
    override var symbol: BirClassSymbol
        get() = _symbol!!
        set(value) { val old = _symbol; _symbol = value; referenceChanged(old, value) }
    override fun acceptReferences(visitor: BirReferenceVisitor) {
        _symbol?.let { visitor.visitReference(this, it) }
    }
}

class BirGetEnumValueImpl : BirGetEnumValue() {
    override val kindId: Int get() = 19
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField var _symbol: BirEnumEntrySymbol? = null
    override var symbol: BirEnumEntrySymbol
        get() = _symbol!!
        set(value) { val old = _symbol; _symbol = value; referenceChanged(old, value) }
    override fun acceptReferences(visitor: BirReferenceVisitor) {
        _symbol?.let { visitor.visitReference(this, it) }
    }
}

class BirRawFunctionReferenceImpl : BirRawFunctionReference() {
    override val kindId: Int get() = 20
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField var _symbol: BirFunctionSymbol? = null
    override var symbol: BirFunctionSymbol
        get() = _symbol!!
        set(value) { val old = _symbol; _symbol = value; referenceChanged(old, value) }
    override fun acceptReferences(visitor: BirReferenceVisitor) {
        _symbol?.let { visitor.visitReference(this, it) }
    }
}

class BirBlockImpl : BirBlock() {
    override val kindId: Int get() = 21
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField val _statements: BirChildList<BirStatement> = BirChildList(this)
    override val statements: MutableList<BirStatement> get() = _statements
    override var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin? = null
        set(value) { field = value; changed() }
    override fun acceptChildren(visitor: BirVisitor) {
        _statements.acceptEach(visitor)
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_statements.replace(old, new)) return true
        return false
    }
}

class BirCompositeImpl : BirComposite() {
    override val kindId: Int get() = 22
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField val _statements: BirChildList<BirStatement> = BirChildList(this)
    override val statements: MutableList<BirStatement> get() = _statements
    override var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin? = null
        set(value) { field = value; changed() }
    override fun acceptChildren(visitor: BirVisitor) {
        _statements.acceptEach(visitor)
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_statements.replace(old, new)) return true
        return false
    }
}

class BirReturnableBlockImpl : BirReturnableBlock() {
    override val kindId: Int get() = 23
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField val _statements: BirChildList<BirStatement> = BirChildList(this)
    override val statements: MutableList<BirStatement> get() = _statements
    override var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin? = null
        set(value) { field = value; changed() }
    override fun acceptChildren(visitor: BirVisitor) {
        _statements.acceptEach(visitor)
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_statements.replace(old, new)) return true
        return false
    }
}

class BirInlinedFunctionBlockImpl : BirInlinedFunctionBlock() {
    override val kindId: Int get() = 24
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField val _statements: BirChildList<BirStatement> = BirChildList(this)
    override val statements: MutableList<BirStatement> get() = _statements
    override var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin? = null
        set(value) { field = value; changed() }
    override var inlinedFunctionStartOffset: kotlin.Int = 0
        set(value) { field = value; changed() }
    override var inlinedFunctionEndOffset: kotlin.Int = 0
        set(value) { field = value; changed() }
    @JvmField var _inlinedFunctionSymbol: BirFunctionSymbol? = null
    override var inlinedFunctionSymbol: BirFunctionSymbol?
        get() = _inlinedFunctionSymbol
        set(value) { val old = _inlinedFunctionSymbol; _inlinedFunctionSymbol = value; referenceChanged(old, value) }
    private var _inlinedFunctionFileEntry: org.jetbrains.kotlin.ir.IrFileEntry? = null
    override var inlinedFunctionFileEntry: org.jetbrains.kotlin.ir.IrFileEntry
        get() = _inlinedFunctionFileEntry!!
        set(value) { _inlinedFunctionFileEntry = value; changed() }
    override fun acceptChildren(visitor: BirVisitor) {
        _statements.acceptEach(visitor)
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_statements.replace(old, new)) return true
        return false
    }
    override fun acceptReferences(visitor: BirReferenceVisitor) {
        _inlinedFunctionSymbol?.let { visitor.visitReference(this, it) }
    }
}

class BirSyntheticBodyImpl : BirSyntheticBody() {
    override val kindId: Int get() = 25
    private var _kind: org.jetbrains.kotlin.ir.expressions.IrSyntheticBodyKind? = null
    override var kind: org.jetbrains.kotlin.ir.expressions.IrSyntheticBodyKind
        get() = _kind!!
        set(value) { _kind = value; changed() }
}

class BirBreakImpl : BirBreak() {
    override val kindId: Int get() = 26
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    private var _loop: BirLoop? = null
    override var loop: BirLoop
        get() = _loop!!
        set(value) { _loop = value; changed() }
    override var label: kotlin.String? = null
        set(value) { field = value; changed() }
}

class BirContinueImpl : BirContinue() {
    override val kindId: Int get() = 27
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    private var _loop: BirLoop? = null
    override var loop: BirLoop
        get() = _loop!!
        set(value) { _loop = value; changed() }
    override var label: kotlin.String? = null
        set(value) { field = value; changed() }
}

class BirCallImpl : BirCall() {
    override val kindId: Int get() = 28
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    override var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin? = null
        set(value) { field = value; changed() }
    @JvmField val _arguments: BirChildList<BirExpression?> = BirChildList(this)
    override val arguments: MutableList<BirExpression?> get() = _arguments
    @JvmField var _typeArguments: BirDataList<org.jetbrains.kotlin.ir.types.IrType?>? = null
    override val typeArguments: MutableList<org.jetbrains.kotlin.ir.types.IrType?> get() = _typeArguments ?: BirDataList<org.jetbrains.kotlin.ir.types.IrType?>(this).also { _typeArguments = it }
    @JvmField var _symbol: BirSimpleFunctionSymbol? = null
    override var symbol: BirSimpleFunctionSymbol
        get() = _symbol!!
        set(value) { val old = _symbol; _symbol = value; referenceChanged(old, value) }
    @JvmField var _superQualifierSymbol: BirClassSymbol? = null
    override var superQualifierSymbol: BirClassSymbol?
        get() = _superQualifierSymbol
        set(value) { val old = _superQualifierSymbol; _superQualifierSymbol = value; referenceChanged(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _arguments.acceptEach(visitor)
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_arguments.replace(old, new)) return true
        return false
    }
    override fun acceptReferences(visitor: BirReferenceVisitor) {
        _symbol?.let { visitor.visitReference(this, it) }
        _superQualifierSymbol?.let { visitor.visitReference(this, it) }
    }
}

class BirFunctionReferenceImpl : BirFunctionReference() {
    override val kindId: Int get() = 29
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    override var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin? = null
        set(value) { field = value; changed() }
    @JvmField val _arguments: BirChildList<BirExpression?> = BirChildList(this)
    override val arguments: MutableList<BirExpression?> get() = _arguments
    @JvmField var _typeArguments: BirDataList<org.jetbrains.kotlin.ir.types.IrType?>? = null
    override val typeArguments: MutableList<org.jetbrains.kotlin.ir.types.IrType?> get() = _typeArguments ?: BirDataList<org.jetbrains.kotlin.ir.types.IrType?>(this).also { _typeArguments = it }
    @JvmField var _symbol: BirFunctionSymbol? = null
    override var symbol: BirFunctionSymbol
        get() = _symbol!!
        set(value) { val old = _symbol; _symbol = value; referenceChanged(old, value) }
    @JvmField var _reflectionTarget: BirFunctionSymbol? = null
    override var reflectionTarget: BirFunctionSymbol?
        get() = _reflectionTarget
        set(value) { val old = _reflectionTarget; _reflectionTarget = value; referenceChanged(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _arguments.acceptEach(visitor)
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_arguments.replace(old, new)) return true
        return false
    }
    override fun acceptReferences(visitor: BirReferenceVisitor) {
        _symbol?.let { visitor.visitReference(this, it) }
        _reflectionTarget?.let { visitor.visitReference(this, it) }
    }
}

class BirPropertyReferenceImpl : BirPropertyReference() {
    override val kindId: Int get() = 30
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    override var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin? = null
        set(value) { field = value; changed() }
    @JvmField val _arguments: BirChildList<BirExpression?> = BirChildList(this)
    override val arguments: MutableList<BirExpression?> get() = _arguments
    @JvmField var _typeArguments: BirDataList<org.jetbrains.kotlin.ir.types.IrType?>? = null
    override val typeArguments: MutableList<org.jetbrains.kotlin.ir.types.IrType?> get() = _typeArguments ?: BirDataList<org.jetbrains.kotlin.ir.types.IrType?>(this).also { _typeArguments = it }
    @JvmField var _symbol: BirPropertySymbol? = null
    override var symbol: BirPropertySymbol
        get() = _symbol!!
        set(value) { val old = _symbol; _symbol = value; referenceChanged(old, value) }
    @JvmField var _field: BirFieldSymbol? = null
    override var field: BirFieldSymbol?
        get() = _field
        set(value) { val old = _field; _field = value; referenceChanged(old, value) }
    @JvmField var _getter: BirSimpleFunctionSymbol? = null
    override var getter: BirSimpleFunctionSymbol?
        get() = _getter
        set(value) { val old = _getter; _getter = value; referenceChanged(old, value) }
    @JvmField var _setter: BirSimpleFunctionSymbol? = null
    override var setter: BirSimpleFunctionSymbol?
        get() = _setter
        set(value) { val old = _setter; _setter = value; referenceChanged(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _arguments.acceptEach(visitor)
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_arguments.replace(old, new)) return true
        return false
    }
    override fun acceptReferences(visitor: BirReferenceVisitor) {
        _symbol?.let { visitor.visitReference(this, it) }
        _field?.let { visitor.visitReference(this, it) }
        _getter?.let { visitor.visitReference(this, it) }
        _setter?.let { visitor.visitReference(this, it) }
    }
}

class BirLocalDelegatedPropertyReferenceImpl : BirLocalDelegatedPropertyReference() {
    override val kindId: Int get() = 31
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    override var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin? = null
        set(value) { field = value; changed() }
    @JvmField val _arguments: BirChildList<BirExpression?> = BirChildList(this)
    override val arguments: MutableList<BirExpression?> get() = _arguments
    @JvmField var _typeArguments: BirDataList<org.jetbrains.kotlin.ir.types.IrType?>? = null
    override val typeArguments: MutableList<org.jetbrains.kotlin.ir.types.IrType?> get() = _typeArguments ?: BirDataList<org.jetbrains.kotlin.ir.types.IrType?>(this).also { _typeArguments = it }
    @JvmField var _symbol: BirLocalDelegatedPropertySymbol? = null
    override var symbol: BirLocalDelegatedPropertySymbol
        get() = _symbol!!
        set(value) { val old = _symbol; _symbol = value; referenceChanged(old, value) }
    @JvmField var _delegate: BirVariableSymbol? = null
    override var delegate: BirVariableSymbol
        get() = _delegate!!
        set(value) { val old = _delegate; _delegate = value; referenceChanged(old, value) }
    @JvmField var _getter: BirSimpleFunctionSymbol? = null
    override var getter: BirSimpleFunctionSymbol
        get() = _getter!!
        set(value) { val old = _getter; _getter = value; referenceChanged(old, value) }
    @JvmField var _setter: BirSimpleFunctionSymbol? = null
    override var setter: BirSimpleFunctionSymbol?
        get() = _setter
        set(value) { val old = _setter; _setter = value; referenceChanged(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _arguments.acceptEach(visitor)
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_arguments.replace(old, new)) return true
        return false
    }
    override fun acceptReferences(visitor: BirReferenceVisitor) {
        _symbol?.let { visitor.visitReference(this, it) }
        _delegate?.let { visitor.visitReference(this, it) }
        _getter?.let { visitor.visitReference(this, it) }
        _setter?.let { visitor.visitReference(this, it) }
    }
}

class BirRichFunctionReferenceImpl : BirRichFunctionReference() {
    override val kindId: Int get() = 32
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField var _reflectionTargetSymbol: BirFunctionSymbol? = null
    override var reflectionTargetSymbol: BirFunctionSymbol?
        get() = _reflectionTargetSymbol
        set(value) { val old = _reflectionTargetSymbol; _reflectionTargetSymbol = value; referenceChanged(old, value) }
    @JvmField val _boundValues: BirChildList<BirExpression> = BirChildList(this)
    override val boundValues: MutableList<BirExpression> get() = _boundValues
    override var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin? = null
        set(value) { field = value; changed() }
    @JvmField var _overriddenFunctionSymbol: BirSimpleFunctionSymbol? = null
    override var overriddenFunctionSymbol: BirSimpleFunctionSymbol
        get() = _overriddenFunctionSymbol!!
        set(value) { val old = _overriddenFunctionSymbol; _overriddenFunctionSymbol = value; referenceChanged(old, value) }
    @JvmField var _invokeFunction: BirSimpleFunction? = null
    override var invokeFunction: BirSimpleFunction
        get() = _invokeFunction!!
        set(value) { val old = _invokeFunction; _invokeFunction = value; childReplaced(old, value) }
    override var hasUnitConversion: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var hasSuspendConversion: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var hasVarargConversion: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override var isRestrictedSuspension: kotlin.Boolean = false
        set(value) { field = value; changed() }
    override fun acceptChildren(visitor: BirVisitor) {
        _boundValues.acceptEach(visitor)
        _invokeFunction?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_boundValues.replace(old, new)) return true
        if (_invokeFunction === old) { invokeFunction = new as BirSimpleFunction; return true }
        return false
    }
    override fun acceptReferences(visitor: BirReferenceVisitor) {
        _reflectionTargetSymbol?.let { visitor.visitReference(this, it) }
        _overriddenFunctionSymbol?.let { visitor.visitReference(this, it) }
    }
}

class BirRichPropertyReferenceImpl : BirRichPropertyReference() {
    override val kindId: Int get() = 33
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField var _reflectionTargetSymbol: BirDeclarationWithAccessorsSymbol? = null
    override var reflectionTargetSymbol: BirDeclarationWithAccessorsSymbol?
        get() = _reflectionTargetSymbol
        set(value) { val old = _reflectionTargetSymbol; _reflectionTargetSymbol = value; referenceChanged(old, value) }
    @JvmField val _boundValues: BirChildList<BirExpression> = BirChildList(this)
    override val boundValues: MutableList<BirExpression> get() = _boundValues
    override var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin? = null
        set(value) { field = value; changed() }
    @JvmField var _getterFunction: BirSimpleFunction? = null
    override var getterFunction: BirSimpleFunction
        get() = _getterFunction!!
        set(value) { val old = _getterFunction; _getterFunction = value; childReplaced(old, value) }
    @JvmField var _setterFunction: BirSimpleFunction? = null
    override var setterFunction: BirSimpleFunction?
        get() = _setterFunction
        set(value) { val old = _setterFunction; _setterFunction = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _boundValues.acceptEach(visitor)
        _getterFunction?.let { visitor.visitElement(it as BirElementBase) }
        _setterFunction?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_boundValues.replace(old, new)) return true
        if (_getterFunction === old) { getterFunction = new as BirSimpleFunction; return true }
        if (_setterFunction === old) { setterFunction = new as BirSimpleFunction?; return true }
        return false
    }
    override fun acceptReferences(visitor: BirReferenceVisitor) {
        _reflectionTargetSymbol?.let { visitor.visitReference(this, it) }
    }
}

class BirClassReferenceImpl : BirClassReference() {
    override val kindId: Int get() = 34
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField var _symbol: BirClassifierSymbol? = null
    override var symbol: BirClassifierSymbol
        get() = _symbol!!
        set(value) { val old = _symbol; _symbol = value; referenceChanged(old, value) }
    private var _classType: org.jetbrains.kotlin.ir.types.IrType? = null
    override var classType: org.jetbrains.kotlin.ir.types.IrType
        get() = _classType!!
        set(value) { _classType = value; changed() }
    override fun acceptReferences(visitor: BirReferenceVisitor) {
        _symbol?.let { visitor.visitReference(this, it) }
    }
}

class BirConstImpl : BirConst() {
    override val kindId: Int get() = 35
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    private var _kind: org.jetbrains.kotlin.ir.expressions.IrConstKind? = null
    override var kind: org.jetbrains.kotlin.ir.expressions.IrConstKind
        get() = _kind!!
        set(value) { _kind = value; changed() }
    override var value: kotlin.Any? = null
        set(value) { field = value; changed() }
}

class BirConstantPrimitiveImpl : BirConstantPrimitive() {
    override val kindId: Int get() = 36
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField var _value: BirConst? = null
    override var value: BirConst
        get() = _value!!
        set(value) { val old = _value; _value = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _value?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_value === old) { value = new as BirConst; return true }
        return false
    }
}

class BirConstantObjectImpl : BirConstantObject() {
    override val kindId: Int get() = 37
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField var _constructor: BirConstructorSymbol? = null
    override var constructor: BirConstructorSymbol
        get() = _constructor!!
        set(value) { val old = _constructor; _constructor = value; referenceChanged(old, value) }
    @JvmField val _valueArguments: BirChildList<BirConstantValue> = BirChildList(this)
    override val valueArguments: MutableList<BirConstantValue> get() = _valueArguments
    @JvmField var _typeArguments: BirDataList<org.jetbrains.kotlin.ir.types.IrType>? = null
    override val typeArguments: MutableList<org.jetbrains.kotlin.ir.types.IrType> get() = _typeArguments ?: BirDataList<org.jetbrains.kotlin.ir.types.IrType>(this).also { _typeArguments = it }
    override fun acceptChildren(visitor: BirVisitor) {
        _valueArguments.acceptEach(visitor)
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_valueArguments.replace(old, new)) return true
        return false
    }
    override fun acceptReferences(visitor: BirReferenceVisitor) {
        _constructor?.let { visitor.visitReference(this, it) }
    }
}

class BirConstantArrayImpl : BirConstantArray() {
    override val kindId: Int get() = 38
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField val _elements: BirChildList<BirConstantValue> = BirChildList(this)
    override val elements: MutableList<BirConstantValue> get() = _elements
    override fun acceptChildren(visitor: BirVisitor) {
        _elements.acceptEach(visitor)
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_elements.replace(old, new)) return true
        return false
    }
}

class BirDelegatingConstructorCallImpl : BirDelegatingConstructorCall() {
    override val kindId: Int get() = 39
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    override var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin? = null
        set(value) { field = value; changed() }
    @JvmField val _arguments: BirChildList<BirExpression?> = BirChildList(this)
    override val arguments: MutableList<BirExpression?> get() = _arguments
    @JvmField var _typeArguments: BirDataList<org.jetbrains.kotlin.ir.types.IrType?>? = null
    override val typeArguments: MutableList<org.jetbrains.kotlin.ir.types.IrType?> get() = _typeArguments ?: BirDataList<org.jetbrains.kotlin.ir.types.IrType?>(this).also { _typeArguments = it }
    @JvmField var _symbol: BirConstructorSymbol? = null
    override var symbol: BirConstructorSymbol
        get() = _symbol!!
        set(value) { val old = _symbol; _symbol = value; referenceChanged(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _arguments.acceptEach(visitor)
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_arguments.replace(old, new)) return true
        return false
    }
    override fun acceptReferences(visitor: BirReferenceVisitor) {
        _symbol?.let { visitor.visitReference(this, it) }
    }
}

class BirDynamicOperatorExpressionImpl : BirDynamicOperatorExpression() {
    override val kindId: Int get() = 40
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    private var _operator: org.jetbrains.kotlin.ir.expressions.IrDynamicOperator? = null
    override var operator: org.jetbrains.kotlin.ir.expressions.IrDynamicOperator
        get() = _operator!!
        set(value) { _operator = value; changed() }
    @JvmField var _receiver: BirExpression? = null
    override var receiver: BirExpression
        get() = _receiver!!
        set(value) { val old = _receiver; _receiver = value; childReplaced(old, value) }
    @JvmField val _arguments: BirChildList<BirExpression> = BirChildList(this)
    override val arguments: MutableList<BirExpression> get() = _arguments
    override fun acceptChildren(visitor: BirVisitor) {
        _receiver?.let { visitor.visitElement(it as BirElementBase) }
        _arguments.acceptEach(visitor)
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_receiver === old) { receiver = new as BirExpression; return true }
        if (_arguments.replace(old, new)) return true
        return false
    }
}

class BirDynamicMemberExpressionImpl : BirDynamicMemberExpression() {
    override val kindId: Int get() = 41
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    private var _memberName: kotlin.String? = null
    override var memberName: kotlin.String
        get() = _memberName!!
        set(value) { _memberName = value; changed() }
    @JvmField var _receiver: BirExpression? = null
    override var receiver: BirExpression
        get() = _receiver!!
        set(value) { val old = _receiver; _receiver = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _receiver?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_receiver === old) { receiver = new as BirExpression; return true }
        return false
    }
}

class BirEnumConstructorCallImpl : BirEnumConstructorCall() {
    override val kindId: Int get() = 42
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    override var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin? = null
        set(value) { field = value; changed() }
    @JvmField val _arguments: BirChildList<BirExpression?> = BirChildList(this)
    override val arguments: MutableList<BirExpression?> get() = _arguments
    @JvmField var _typeArguments: BirDataList<org.jetbrains.kotlin.ir.types.IrType?>? = null
    override val typeArguments: MutableList<org.jetbrains.kotlin.ir.types.IrType?> get() = _typeArguments ?: BirDataList<org.jetbrains.kotlin.ir.types.IrType?>(this).also { _typeArguments = it }
    @JvmField var _symbol: BirConstructorSymbol? = null
    override var symbol: BirConstructorSymbol
        get() = _symbol!!
        set(value) { val old = _symbol; _symbol = value; referenceChanged(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _arguments.acceptEach(visitor)
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_arguments.replace(old, new)) return true
        return false
    }
    override fun acceptReferences(visitor: BirReferenceVisitor) {
        _symbol?.let { visitor.visitReference(this, it) }
    }
}

class BirErrorExpressionImpl : BirErrorExpression() {
    override val kindId: Int get() = 43
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    private var _description: kotlin.String? = null
    override var description: kotlin.String
        get() = _description!!
        set(value) { _description = value; changed() }
}

class BirErrorCallExpressionImpl : BirErrorCallExpression() {
    override val kindId: Int get() = 44
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    private var _description: kotlin.String? = null
    override var description: kotlin.String
        get() = _description!!
        set(value) { _description = value; changed() }
    @JvmField var _explicitReceiver: BirExpression? = null
    override var explicitReceiver: BirExpression?
        get() = _explicitReceiver
        set(value) { val old = _explicitReceiver; _explicitReceiver = value; childReplaced(old, value) }
    @JvmField val _arguments: BirChildList<BirExpression> = BirChildList(this)
    override val arguments: MutableList<BirExpression> get() = _arguments
    override fun acceptChildren(visitor: BirVisitor) {
        _explicitReceiver?.let { visitor.visitElement(it as BirElementBase) }
        _arguments.acceptEach(visitor)
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_explicitReceiver === old) { explicitReceiver = new as BirExpression?; return true }
        if (_arguments.replace(old, new)) return true
        return false
    }
}

class BirGetFieldImpl : BirGetField() {
    override val kindId: Int get() = 45
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField var _symbol: BirFieldSymbol? = null
    override var symbol: BirFieldSymbol
        get() = _symbol!!
        set(value) { val old = _symbol; _symbol = value; referenceChanged(old, value) }
    @JvmField var _superQualifierSymbol: BirClassSymbol? = null
    override var superQualifierSymbol: BirClassSymbol?
        get() = _superQualifierSymbol
        set(value) { val old = _superQualifierSymbol; _superQualifierSymbol = value; referenceChanged(old, value) }
    @JvmField var _receiver: BirExpression? = null
    override var receiver: BirExpression?
        get() = _receiver
        set(value) { val old = _receiver; _receiver = value; childReplaced(old, value) }
    override var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin? = null
        set(value) { field = value; changed() }
    override fun acceptChildren(visitor: BirVisitor) {
        _receiver?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_receiver === old) { receiver = new as BirExpression?; return true }
        return false
    }
    override fun acceptReferences(visitor: BirReferenceVisitor) {
        _symbol?.let { visitor.visitReference(this, it) }
        _superQualifierSymbol?.let { visitor.visitReference(this, it) }
    }
}

class BirSetFieldImpl : BirSetField() {
    override val kindId: Int get() = 46
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField var _symbol: BirFieldSymbol? = null
    override var symbol: BirFieldSymbol
        get() = _symbol!!
        set(value) { val old = _symbol; _symbol = value; referenceChanged(old, value) }
    @JvmField var _superQualifierSymbol: BirClassSymbol? = null
    override var superQualifierSymbol: BirClassSymbol?
        get() = _superQualifierSymbol
        set(value) { val old = _superQualifierSymbol; _superQualifierSymbol = value; referenceChanged(old, value) }
    @JvmField var _receiver: BirExpression? = null
    override var receiver: BirExpression?
        get() = _receiver
        set(value) { val old = _receiver; _receiver = value; childReplaced(old, value) }
    override var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin? = null
        set(value) { field = value; changed() }
    @JvmField var _value: BirExpression? = null
    override var value: BirExpression
        get() = _value!!
        set(value) { val old = _value; _value = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _receiver?.let { visitor.visitElement(it as BirElementBase) }
        _value?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_receiver === old) { receiver = new as BirExpression?; return true }
        if (_value === old) { value = new as BirExpression; return true }
        return false
    }
    override fun acceptReferences(visitor: BirReferenceVisitor) {
        _symbol?.let { visitor.visitReference(this, it) }
        _superQualifierSymbol?.let { visitor.visitReference(this, it) }
    }
}

class BirFunctionExpressionImpl : BirFunctionExpression() {
    override val kindId: Int get() = 47
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    private var _origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin? = null
    override var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
        get() = _origin!!
        set(value) { _origin = value; changed() }
    @JvmField var _function: BirSimpleFunction? = null
    override var function: BirSimpleFunction
        get() = _function!!
        set(value) { val old = _function; _function = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _function?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_function === old) { function = new as BirSimpleFunction; return true }
        return false
    }
}

class BirGetClassImpl : BirGetClass() {
    override val kindId: Int get() = 48
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField var _argument: BirExpression? = null
    override var argument: BirExpression
        get() = _argument!!
        set(value) { val old = _argument; _argument = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _argument?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_argument === old) { argument = new as BirExpression; return true }
        return false
    }
}

class BirInstanceInitializerCallImpl : BirInstanceInitializerCall() {
    override val kindId: Int get() = 49
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField var _classSymbol: BirClassSymbol? = null
    override var classSymbol: BirClassSymbol
        get() = _classSymbol!!
        set(value) { val old = _classSymbol; _classSymbol = value; referenceChanged(old, value) }
    override fun acceptReferences(visitor: BirReferenceVisitor) {
        _classSymbol?.let { visitor.visitReference(this, it) }
    }
}

class BirWhileLoopImpl : BirWhileLoop() {
    override val kindId: Int get() = 50
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    override var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin? = null
        set(value) { field = value; changed() }
    @JvmField var _condition: BirExpression? = null
    override var condition: BirExpression
        get() = _condition!!
        set(value) { val old = _condition; _condition = value; childReplaced(old, value) }
    override var label: kotlin.String? = null
        set(value) { field = value; changed() }
    @JvmField var _body: BirExpression? = null
    override var body: BirExpression?
        get() = _body
        set(value) { val old = _body; _body = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _condition?.let { visitor.visitElement(it as BirElementBase) }
        _body?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_condition === old) { condition = new as BirExpression; return true }
        if (_body === old) { body = new as BirExpression?; return true }
        return false
    }
}

class BirDoWhileLoopImpl : BirDoWhileLoop() {
    override val kindId: Int get() = 51
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    override var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin? = null
        set(value) { field = value; changed() }
    @JvmField var _condition: BirExpression? = null
    override var condition: BirExpression
        get() = _condition!!
        set(value) { val old = _condition; _condition = value; childReplaced(old, value) }
    override var label: kotlin.String? = null
        set(value) { field = value; changed() }
    @JvmField var _body: BirExpression? = null
    override var body: BirExpression?
        get() = _body
        set(value) { val old = _body; _body = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _body?.let { visitor.visitElement(it as BirElementBase) }
        _condition?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_condition === old) { condition = new as BirExpression; return true }
        if (_body === old) { body = new as BirExpression?; return true }
        return false
    }
}

class BirReturnImpl : BirReturn() {
    override val kindId: Int get() = 52
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField var _value: BirExpression? = null
    override var value: BirExpression
        get() = _value!!
        set(value) { val old = _value; _value = value; childReplaced(old, value) }
    @JvmField var _returnTargetSymbol: BirReturnTargetSymbol? = null
    override var returnTargetSymbol: BirReturnTargetSymbol
        get() = _returnTargetSymbol!!
        set(value) { val old = _returnTargetSymbol; _returnTargetSymbol = value; referenceChanged(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _value?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_value === old) { value = new as BirExpression; return true }
        return false
    }
    override fun acceptReferences(visitor: BirReferenceVisitor) {
        _returnTargetSymbol?.let { visitor.visitReference(this, it) }
    }
}

class BirStringConcatenationImpl : BirStringConcatenation() {
    override val kindId: Int get() = 53
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField val _arguments: BirChildList<BirExpression> = BirChildList(this)
    override val arguments: MutableList<BirExpression> get() = _arguments
    override fun acceptChildren(visitor: BirVisitor) {
        _arguments.acceptEach(visitor)
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_arguments.replace(old, new)) return true
        return false
    }
}

class BirSuspensionPointImpl : BirSuspensionPoint() {
    override val kindId: Int get() = 54
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField var _suspensionPointIdParameter: BirVariable? = null
    override var suspensionPointIdParameter: BirVariable
        get() = _suspensionPointIdParameter!!
        set(value) { val old = _suspensionPointIdParameter; _suspensionPointIdParameter = value; childReplaced(old, value) }
    @JvmField var _result: BirExpression? = null
    override var result: BirExpression
        get() = _result!!
        set(value) { val old = _result; _result = value; childReplaced(old, value) }
    @JvmField var _resumeResult: BirExpression? = null
    override var resumeResult: BirExpression
        get() = _resumeResult!!
        set(value) { val old = _resumeResult; _resumeResult = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _suspensionPointIdParameter?.let { visitor.visitElement(it as BirElementBase) }
        _result?.let { visitor.visitElement(it as BirElementBase) }
        _resumeResult?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_suspensionPointIdParameter === old) { suspensionPointIdParameter = new as BirVariable; return true }
        if (_result === old) { result = new as BirExpression; return true }
        if (_resumeResult === old) { resumeResult = new as BirExpression; return true }
        return false
    }
}

class BirSuspendableExpressionImpl : BirSuspendableExpression() {
    override val kindId: Int get() = 55
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField var _suspensionPointId: BirExpression? = null
    override var suspensionPointId: BirExpression
        get() = _suspensionPointId!!
        set(value) { val old = _suspensionPointId; _suspensionPointId = value; childReplaced(old, value) }
    @JvmField var _result: BirExpression? = null
    override var result: BirExpression
        get() = _result!!
        set(value) { val old = _result; _result = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _suspensionPointId?.let { visitor.visitElement(it as BirElementBase) }
        _result?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_suspensionPointId === old) { suspensionPointId = new as BirExpression; return true }
        if (_result === old) { result = new as BirExpression; return true }
        return false
    }
}

class BirThrowImpl : BirThrow() {
    override val kindId: Int get() = 56
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField var _value: BirExpression? = null
    override var value: BirExpression
        get() = _value!!
        set(value) { val old = _value; _value = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _value?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_value === old) { value = new as BirExpression; return true }
        return false
    }
}

class BirTryImpl : BirTry() {
    override val kindId: Int get() = 57
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField var _tryResult: BirExpression? = null
    override var tryResult: BirExpression
        get() = _tryResult!!
        set(value) { val old = _tryResult; _tryResult = value; childReplaced(old, value) }
    @JvmField val _catches: BirChildList<BirCatch> = BirChildList(this)
    override val catches: MutableList<BirCatch> get() = _catches
    @JvmField var _finallyExpression: BirExpression? = null
    override var finallyExpression: BirExpression?
        get() = _finallyExpression
        set(value) { val old = _finallyExpression; _finallyExpression = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _tryResult?.let { visitor.visitElement(it as BirElementBase) }
        _catches.acceptEach(visitor)
        _finallyExpression?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_tryResult === old) { tryResult = new as BirExpression; return true }
        if (_catches.replace(old, new)) return true
        if (_finallyExpression === old) { finallyExpression = new as BirExpression?; return true }
        return false
    }
}

class BirCatchImpl : BirCatch() {
    override val kindId: Int get() = 58
    @JvmField var _catchParameter: BirVariable? = null
    override var catchParameter: BirVariable
        get() = _catchParameter!!
        set(value) { val old = _catchParameter; _catchParameter = value; childReplaced(old, value) }
    @JvmField var _result: BirExpression? = null
    override var result: BirExpression
        get() = _result!!
        set(value) { val old = _result; _result = value; childReplaced(old, value) }
    override var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin? = null
        set(value) { field = value; changed() }
    override fun acceptChildren(visitor: BirVisitor) {
        _catchParameter?.let { visitor.visitElement(it as BirElementBase) }
        _result?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_catchParameter === old) { catchParameter = new as BirVariable; return true }
        if (_result === old) { result = new as BirExpression; return true }
        return false
    }
}

class BirTypeOperatorCallImpl : BirTypeOperatorCall() {
    override val kindId: Int get() = 59
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    private var _operator: org.jetbrains.kotlin.ir.expressions.IrTypeOperator? = null
    override var operator: org.jetbrains.kotlin.ir.expressions.IrTypeOperator
        get() = _operator!!
        set(value) { _operator = value; changed() }
    @JvmField var _argument: BirExpression? = null
    override var argument: BirExpression
        get() = _argument!!
        set(value) { val old = _argument; _argument = value; childReplaced(old, value) }
    private var _typeOperand: org.jetbrains.kotlin.ir.types.IrType? = null
    override var typeOperand: org.jetbrains.kotlin.ir.types.IrType
        get() = _typeOperand!!
        set(value) { _typeOperand = value; changed() }
    override fun acceptChildren(visitor: BirVisitor) {
        _argument?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_argument === old) { argument = new as BirExpression; return true }
        return false
    }
}

class BirGetValueImpl : BirGetValue() {
    override val kindId: Int get() = 60
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField var _symbol: BirValueSymbol? = null
    override var symbol: BirValueSymbol
        get() = _symbol!!
        set(value) { val old = _symbol; _symbol = value; referenceChanged(old, value) }
    override var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin? = null
        set(value) { field = value; changed() }
    override fun acceptReferences(visitor: BirReferenceVisitor) {
        _symbol?.let { visitor.visitReference(this, it) }
    }
}

class BirSetValueImpl : BirSetValue() {
    override val kindId: Int get() = 61
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    @JvmField var _symbol: BirValueSymbol? = null
    override var symbol: BirValueSymbol
        get() = _symbol!!
        set(value) { val old = _symbol; _symbol = value; referenceChanged(old, value) }
    override var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin? = null
        set(value) { field = value; changed() }
    @JvmField var _value: BirExpression? = null
    override var value: BirExpression
        get() = _value!!
        set(value) { val old = _value; _value = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _value?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_value === old) { value = new as BirExpression; return true }
        return false
    }
    override fun acceptReferences(visitor: BirReferenceVisitor) {
        _symbol?.let { visitor.visitReference(this, it) }
    }
}

class BirVarargImpl : BirVararg() {
    override val kindId: Int get() = 62
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    private var _varargElementType: org.jetbrains.kotlin.ir.types.IrType? = null
    override var varargElementType: org.jetbrains.kotlin.ir.types.IrType
        get() = _varargElementType!!
        set(value) { _varargElementType = value; changed() }
    @JvmField val _elements: BirChildList<BirVarargElement> = BirChildList(this)
    override val elements: MutableList<BirVarargElement> get() = _elements
    override fun acceptChildren(visitor: BirVisitor) {
        _elements.acceptEach(visitor)
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_elements.replace(old, new)) return true
        return false
    }
}

class BirSpreadElementImpl : BirSpreadElement() {
    override val kindId: Int get() = 63
    @JvmField var _expression: BirExpression? = null
    override var expression: BirExpression
        get() = _expression!!
        set(value) { val old = _expression; _expression = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _expression?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_expression === old) { expression = new as BirExpression; return true }
        return false
    }
}

class BirWhenImpl : BirWhen() {
    override val kindId: Int get() = 64
    private var _type: org.jetbrains.kotlin.ir.types.IrType? = null
    override var type: org.jetbrains.kotlin.ir.types.IrType
        get() = _type!!
        set(value) { _type = value; changed() }
    override var origin: org.jetbrains.kotlin.ir.expressions.IrStatementOrigin? = null
        set(value) { field = value; changed() }
    @JvmField val _branches: BirChildList<BirBranch> = BirChildList(this)
    override val branches: MutableList<BirBranch> get() = _branches
    override fun acceptChildren(visitor: BirVisitor) {
        _branches.acceptEach(visitor)
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_branches.replace(old, new)) return true
        return false
    }
}

class BirBranchImpl : BirBranch() {
    override val kindId: Int get() = 65
    @JvmField var _condition: BirExpression? = null
    override var condition: BirExpression
        get() = _condition!!
        set(value) { val old = _condition; _condition = value; childReplaced(old, value) }
    @JvmField var _result: BirExpression? = null
    override var result: BirExpression
        get() = _result!!
        set(value) { val old = _result; _result = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _condition?.let { visitor.visitElement(it as BirElementBase) }
        _result?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_condition === old) { condition = new as BirExpression; return true }
        if (_result === old) { result = new as BirExpression; return true }
        return false
    }
}

class BirElseBranchImpl : BirElseBranch() {
    override val kindId: Int get() = 66
    @JvmField var _condition: BirExpression? = null
    override var condition: BirExpression
        get() = _condition!!
        set(value) { val old = _condition; _condition = value; childReplaced(old, value) }
    @JvmField var _result: BirExpression? = null
    override var result: BirExpression
        get() = _result!!
        set(value) { val old = _result; _result = value; childReplaced(old, value) }
    override fun acceptChildren(visitor: BirVisitor) {
        _condition?.let { visitor.visitElement(it as BirElementBase) }
        _result?.let { visitor.visitElement(it as BirElementBase) }
    }
    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {
        if (_condition === old) { condition = new as BirExpression; return true }
        if (_result === old) { result = new as BirExpression; return true }
        return false
    }
}

val birKindClasses: Array<Class<*>> = arrayOf(
    BirValueParameterImpl::class.java,
    BirClassImpl::class.java,
    BirAnonymousInitializerImpl::class.java,
    BirTypeParameterImpl::class.java,
    BirConstructorImpl::class.java,
    BirEnumEntryImpl::class.java,
    BirFieldImpl::class.java,
    BirLocalDelegatedPropertyImpl::class.java,
    BirPropertyImpl::class.java,
    BirFunctionImpl::class.java,
    BirTypeAliasImpl::class.java,
    BirVariableImpl::class.java,
    BirExternalPackageFragmentImpl::class.java,
    BirFileImpl::class.java,
    BirExpressionBodyImpl::class.java,
    BirBlockBodyImpl::class.java,
    BirConstructorCallImpl::class.java,
    BirAnnotationImpl::class.java,
    BirGetObjectValueImpl::class.java,
    BirGetEnumValueImpl::class.java,
    BirRawFunctionReferenceImpl::class.java,
    BirBlockImpl::class.java,
    BirCompositeImpl::class.java,
    BirReturnableBlockImpl::class.java,
    BirInlinedFunctionBlockImpl::class.java,
    BirSyntheticBodyImpl::class.java,
    BirBreakImpl::class.java,
    BirContinueImpl::class.java,
    BirCallImpl::class.java,
    BirFunctionReferenceImpl::class.java,
    BirPropertyReferenceImpl::class.java,
    BirLocalDelegatedPropertyReferenceImpl::class.java,
    BirRichFunctionReferenceImpl::class.java,
    BirRichPropertyReferenceImpl::class.java,
    BirClassReferenceImpl::class.java,
    BirConstImpl::class.java,
    BirConstantPrimitiveImpl::class.java,
    BirConstantObjectImpl::class.java,
    BirConstantArrayImpl::class.java,
    BirDelegatingConstructorCallImpl::class.java,
    BirDynamicOperatorExpressionImpl::class.java,
    BirDynamicMemberExpressionImpl::class.java,
    BirEnumConstructorCallImpl::class.java,
    BirErrorExpressionImpl::class.java,
    BirErrorCallExpressionImpl::class.java,
    BirGetFieldImpl::class.java,
    BirSetFieldImpl::class.java,
    BirFunctionExpressionImpl::class.java,
    BirGetClassImpl::class.java,
    BirInstanceInitializerCallImpl::class.java,
    BirWhileLoopImpl::class.java,
    BirDoWhileLoopImpl::class.java,
    BirReturnImpl::class.java,
    BirStringConcatenationImpl::class.java,
    BirSuspensionPointImpl::class.java,
    BirSuspendableExpressionImpl::class.java,
    BirThrowImpl::class.java,
    BirTryImpl::class.java,
    BirCatchImpl::class.java,
    BirTypeOperatorCallImpl::class.java,
    BirGetValueImpl::class.java,
    BirSetValueImpl::class.java,
    BirVarargImpl::class.java,
    BirSpreadElementImpl::class.java,
    BirWhenImpl::class.java,
    BirBranchImpl::class.java,
    BirElseBranchImpl::class.java,
)
