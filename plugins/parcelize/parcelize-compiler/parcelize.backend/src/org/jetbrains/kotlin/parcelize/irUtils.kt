/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.parcelize

import org.jetbrains.kotlin.ir.util.erasedUpperBound
import org.jetbrains.kotlin.backend.jvm.ir.representativeUpperBound
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.UNDEFINED_OFFSET
import org.jetbrains.kotlin.ir.builders.*
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.IrClassReferenceImpl
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.symbols.impl.IrFieldSymbolImpl
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.parcelize.ParcelizeNames.CREATE_FROM_PARCEL_NAME
import org.jetbrains.kotlin.parcelize.ParcelizeNames.CREATOR_FQN
import org.jetbrains.kotlin.parcelize.ParcelizeNames.CREATOR_NAME
import org.jetbrains.kotlin.parcelize.ParcelizeNames.NEW_ARRAY_NAME
import org.jetbrains.kotlin.parcelize.ParcelizeNames.PARCELABLE_FQN
import org.jetbrains.kotlin.parcelize.ParcelizeNames.PARCELER_FQN
import org.jetbrains.kotlin.parcelize.ParcelizeNames.WRITE_TO_PARCEL_NAME
import org.jetbrains.kotlin.types.Variance
import org.jetbrains.kotlin.utils.addToStdlib.forEachZipped

private val PARCELIZE_ALLOWED_CLASS_KINDS = listOf(ClassKind.CLASS, ClassKind.OBJECT, ClassKind.ENUM_CLASS)

// true if the class should be processed by the parcelize plugin
fun IrClass.isParcelize(parcelizeAnnotations: List<FqName>): Boolean {
    if (kind == ClassKind.INTERFACE) {
        return isPolymorphicSealed()
    }

    if (kind !in PARCELIZE_ALLOWED_CLASS_KINDS) {
        return false
    }

    if (hasAnyAnnotation(parcelizeAnnotations)) {
        return true
    }

    return superTypes.any { superType ->
        val superClass = superType.classOrNull?.owner ?: return@any false
        superClass.modality == Modality.SEALED && superClass.hasAnyAnnotation(parcelizeAnnotations)
    }
}

// Finds the getter for a pre-existing CREATOR field on the class companion, which is used for manual Parcelable implementations in Kotlin.
val IrClass.creatorGetter: IrSimpleFunctionSymbol?
    get() = companionObject()?.getPropertyGetter(CREATOR_NAME.asString())?.takeIf {
        it.owner.correspondingPropertySymbol?.owner?.backingField?.hasAnnotation(FqName("kotlin.jvm.JvmField")) == true
    }

// true if the class has a static CREATOR field
val IrClass.hasCreatorField: Boolean
    get() = fields.any { field -> field.name == CREATOR_NAME } || creatorGetter != null

// object P : Parceler<T> { fun T.write(parcel: Parcel, flags: Int) ...}
fun IrBuilderWithScope.parcelerWrite(
    parceler: IrClass,
    parcel: IrValueDeclaration,
    flags: IrValueDeclaration,
    value: IrExpression,
) = irCall(parceler.parcelerSymbolByName("write")!!).apply {
    arguments[0] = irGetObject(parceler.symbol)
    arguments[1] = value
    arguments[2] = irGet(parcel)
    arguments[3] = irGet(flags)
}

// object P : Parceler<T> { fun create(parcel: Parcel): T }
fun IrBuilderWithScope.parcelerCreate(parceler: IrClass, parcel: IrValueDeclaration): IrExpression =
    irCall(parceler.parcelerSymbolByName("create")!!).apply {
        arguments[0] = irGetObject(parceler.symbol)
        arguments[1] = irGet(parcel)
    }

// object P: Parceler<T> { fun newArray(size: Int): Array<T> }
fun IrBuilderWithScope.parcelerNewArray(parceler: IrClass?, size: IrValueDeclaration): IrExpression? =
    parceler?.parcelerSymbolByName(NEW_ARRAY_NAME.identifier)?.takeIf {
        // The `newArray` method in `kotlinx.parcelize.Parceler` is stubbed out and we
        // have to produce a new implementation, unless the user overrides it.
        !it.owner.isFakeOverride || it.owner.resolveFakeOverride()?.parentClassOrNull?.fqNameWhenAvailable != PARCELER_FQN
    }?.let { newArraySymbol ->
        irCall(newArraySymbol).apply {
            arguments[0] = irGetObject(parceler.symbol)
            arguments[1] = irGet(size)
        }
    }

// class Parcelable { fun writeToParcel(parcel: Parcel, flags: Int) ...}
fun IrBuilderWithScope.parcelableWriteToParcel(
    parcelableClass: IrClass,
    parcelable: IrExpression,
    parcel: IrExpression,
    flags: IrExpression
): IrExpression {
    val writeToParcel = parcelableClass.functions.first { function ->
        function.name == WRITE_TO_PARCEL_NAME && function.overridesFunctionIn(PARCELABLE_FQN)
    }

    return irCall(writeToParcel).apply {
        arguments[0] = parcelable
        arguments[1] = parcel
        arguments[2] = flags
    }
}

// class C : Parcelable.Creator<T> { fun createFromParcel(parcel: Parcel): T ...}
fun IrBuilderWithScope.parcelableCreatorCreateFromParcel(creator: IrExpression, parcel: IrExpression): IrExpression {
    val createFromParcel = creator.type.getClass()!!.functions.first { function ->
        function.name == CREATE_FROM_PARCEL_NAME && function.overridesFunctionIn(CREATOR_FQN)
    }

    val creatorSupertype = buildList {
        add(creator.type)
        addAll(creator.type.superTypes())
    }.first { it.classFqName == CREATOR_FQN } as? IrSimpleType
    val createdType = creatorSupertype?.arguments?.singleOrNull()?.typeOrNull ?: context.irBuiltIns.anyNType

    return irCall(createFromParcel.symbol, createdType).apply {
        arguments[0] = creator
        arguments[1] = parcel
    }
}

fun IrSimpleFunction.isParcelableCreatorIntrinsic(): Boolean =
    parameters.isEmpty()
            && isInline
            && isTopLevelInPackage("parcelableCreator", FqName("kotlinx.parcelize"))
            && typeParameters.singleOrNull()?.let {
        it.isReified && it.superTypes.singleOrNull()?.classFqName == PARCELABLE_FQN
    } == true

// Construct an expression to access the parcelable creator field in the given class.
fun AndroidIrBuilder.getParcelableCreator(irClass: IrClass): IrExpression {
    // For classes annotated with `Parcelize` in the same module we can
    // use the creator field directly, since we add it ourselves.
    irClass.fields.find { it.name == CREATOR_NAME }?.let { creatorField ->
        return irGetField(null, creatorField)
    }

    // For parcelable classes which do not use `Parcelize`, the creator field
    // will be present as a `JvmField` on the companion object.
    irClass.creatorGetter?.let { getter ->
        return irCall(getter).apply {
            dispatchReceiver = irGetObject(irClass.companionObject()!!.symbol)
        }
    }

    // For classes in different modules, the creator field may not exist,
    // since static fields are not present in the Kotlin metadata.
    // As a workaround we create a synthetic field here together with a
    // field access.
    val creatorType = androidSymbols.androidOsParcelableCreator.typeWith(irClass.symbol.starProjectedType)
    val creatorField = irClass.factory.createField(
        startOffset = UNDEFINED_OFFSET,
        endOffset = UNDEFINED_OFFSET,
        origin = IrDeclarationOrigin.IR_EXTERNAL_DECLARATION_STUB,
        name = CREATOR_NAME,
        visibility = DescriptorVisibilities.PUBLIC,
        symbol = IrFieldSymbolImpl(),
        type = creatorType,
        isFinal = true,
        isStatic = true,
        isExternal = false,
    ).also { it.parent = irClass }

    return irGetField(null, creatorField)
}

// Find a named function declaration which overrides the corresponding function in [Parceler].
// This is more reliable than trying to match the functions signature ourselves, since the frontend
// has already done the work.
private fun IrClass.parcelerSymbolByName(name: String): IrSimpleFunctionSymbol? =
    functions.firstOrNull { function ->
        function.name.asString() == name && function.overridesFunctionIn(PARCELER_FQN)
    }?.symbol

fun IrSimpleFunction.overridesFunctionIn(fqName: FqName): Boolean =
    parentClassOrNull?.fqNameWhenAvailable == fqName || allOverridden().any { it.parentClassOrNull?.fqNameWhenAvailable == fqName }

private fun IrBuilderWithScope.kClassReference(classType: IrType): IrClassReferenceImpl =
    IrClassReferenceImpl(
        startOffset, endOffset, context.irBuiltIns.kClassClass.starProjectedType, context.irBuiltIns.kClassClass, classType
    )

private fun AndroidIrBuilder.kClassToJavaClass(kClassReference: IrExpression): IrCall =
    irGet(androidSymbols.javaLangClass.starProjectedType, null, androidSymbols.kotlinKClassJava.owner.getter!!.symbol).apply {
        arguments[0] = kClassReference
    }

// Produce a static reference to the java class of the given type.
fun AndroidIrBuilder.javaClassReference(classType: IrType): IrCall =
    kClassToJavaClass(kClassReference(classType.erasedUpperBound.symbol.starProjectedType))

fun IrClass.isSubclassOfFqName(fqName: String): Boolean =
    fqNameWhenAvailable?.asString() == fqName || superTypes.any { it.erasedUpperBound.isSubclassOfFqName(fqName) }

inline fun IrBlockBuilder.forUntil(upperBound: IrExpression, loopBody: IrBlockBuilder.(IrValueDeclaration) -> Unit) {
    val indexTemporary = irTemporary(irInt(0), isMutable = true)
    +irWhile().apply {
        condition = irNotEquals(irGet(indexTemporary), upperBound)
        body = irBlock {
            loopBody(indexTemporary)
            val inc = context.irBuiltIns.intClass.getSimpleFunction("inc")!!
            +irSet(indexTemporary.symbol, irCall(inc).apply {
                dispatchReceiver = irGet(indexTemporary)
            })
        }
    }
}

fun IrTypeArgument.upperBoundOrNull(): IrType? =
    when (this) {
        is IrStarProjection -> null
        is IrTypeProjection -> type.takeIf { variance == Variance.OUT_VARIANCE || variance == Variance.INVARIANT }
    }

fun IrTypeArgument.upperBound(builtIns: IrBuiltIns): IrType =
    upperBoundOrNull() ?: builtIns.anyNType

/**
 * Maps the type parameters of this class to the types they take in [instantiation].
 *
 * Explicit `out` or invariant arguments are used as is. Type parameters with star or `in` projections are resolved to their
 * representative upper bound, in which references to sibling type parameters are resolved recursively in the same way.
 * Type parameters that are reached again while being resolved (e.g. `T : Enum<T>`) are erased to break the cycle.
 */
fun IrClass.typeParameterMapping(instantiation: IrType): Map<IrTypeParameterSymbol, IrType> {
    val arguments = (instantiation as? IrSimpleType)?.arguments ?: return emptyMap()
    val explicitArguments = buildMap {
        arguments.forEachZipped(typeParameters) { argument, parameter ->
            argument.upperBoundOrNull()?.let { put(parameter.symbol, it) }
        }
    }
    val visiting = mutableSetOf<IrTypeParameterSymbol>()

    fun resolve(parameter: IrTypeParameterSymbol): IrType {
        explicitArguments[parameter]?.let { return it }
        if (!visiting.add(parameter)) return parameter.owner.defaultType.eraseTypeParameters()
        val bound = parameter.owner.representativeUpperBound
        val substitution = buildMap {
            bound.forEachTypeParameter { referenced ->
                if (referenced.owner.parent == this@typeParameterMapping && referenced !in this) put(referenced, resolve(referenced))
            }
        }
        visiting.remove(parameter)
        return bound.substitute(substitution)
    }

    return buildMap {
        arguments.forEachZipped(typeParameters) { _, parameter -> put(parameter.symbol, resolve(parameter.symbol)) }
    }
}

private fun IrType.forEachTypeParameter(action: (IrTypeParameterSymbol) -> Unit) {
    if (this !is IrSimpleType) return
    (classifier as? IrTypeParameterSymbol)?.let(action)
    arguments.forEach { it.typeOrNull?.forEachTypeParameter(action) }
}

private fun IrClass.getSimpleFunction(name: String): IrSimpleFunctionSymbol? =
    findDeclaration<IrSimpleFunction> { it.name.asString() == name }?.symbol

// This is a version of getPropertyGetter which does not throw when applied to broken lazy classes, such as java.util.HashMap,
// which contains two "size" properties with different visibilities.
fun IrClass.getPropertyGetter(name: String): IrSimpleFunctionSymbol? =
    declarations.filterIsInstance<IrProperty>().firstOrNull { it.name.asString() == name && it.getter != null }?.getter?.symbol
        ?: getSimpleFunction("<get-$name>")

fun IrClass.getMethodWithoutArguments(name: String): IrSimpleFunction =
    functions.first { function ->
        function.name.asString() == name && function.parameters.singleOrNull()?.kind == IrParameterKind.DispatchReceiver
    }

internal fun IrAnnotationContainer.hasAnyAnnotation(fqNames: List<FqName>): Boolean {
    for (fqName in fqNames) {
        if (hasAnnotation(fqName)) {
            return true
        }
    }

    return false
}

internal fun IrAnnotationContainer.getAnyAnnotation(fqNames: List<FqName>): IrAnnotation? {
    for (fqName in fqNames) {
        val annotation = getAnnotation(fqName)
        if (annotation != null) {
            return annotation
        }
    }

    return null
}

internal fun IrClass.isPolymorphicSealed(): Boolean =
    modality == Modality.SEALED && hasAnyAnnotation(ParcelizeNames.POLYMORPHIC_SEALED_CLASS_FQ_NAMES)

internal fun IrClass.getPolymorphicSealedSubclasses(): List<IrClass> =
    declarations.filterIsInstance<IrClass>().filter {
        it.superTypes.any { superType -> superType.classifierOrNull == this.symbol }
    }

internal fun IrClass.findPolymorphicSealedRoot(): IrClass? = (parent as? IrClass)?.takeIf { enclosingClass ->
    enclosingClass.isPolymorphicSealed() && superTypes.any { it.classifierOrNull == enclosingClass.symbol }
}

private var IrClass.defaultPolymorphicSealedTag: Int? by irAttribute(copyByDefault = true)

internal fun IrClass.getPolymorphicSealedTag(sealedRoot: IrClass): Int {
    val tagAnnotation = getAnyAnnotation(ParcelizeNames.PARCEL_TAG_CLASS_FQ_NAMES)
    if (tagAnnotation != null) {
        val tagConst = tagAnnotation.arguments.singleOrNull() as? IrConst
        return (tagConst?.value as? Number)?.toInt()
            ?: error("Expected integer constant for @ParcelTag on ${this.name.asString()}")
    } else {
        defaultPolymorphicSealedTag?.let { return it }

        sealedRoot.getPolymorphicSealedSubclasses().forEachIndexed { index, irClass ->
            irClass.defaultPolymorphicSealedTag = index
        }
        return defaultPolymorphicSealedTag
            ?: error("Subclass ${this.name.asString()} not found among direct subclasses of ${sealedRoot.name.asString()}")
    }
}
