/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.lower

import org.jetbrains.kotlin.backend.common.FileLoweringPass
import org.jetbrains.kotlin.backend.common.ir.createArrayOfExpression
import org.jetbrains.kotlin.backend.common.lower.*
import org.jetbrains.kotlin.backend.common.phaser.PhasePrerequisites
import org.jetbrains.kotlin.backend.konan.IntrinsicType
import org.jetbrains.kotlin.backend.konan.NativeGenerationState
import org.jetbrains.kotlin.backend.konan.NativeLoweringContext
import org.jetbrains.kotlin.backend.konan.descriptors.synthesizedName
import org.jetbrains.kotlin.backend.konan.ir.tryGetIntrinsicType
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.*
import org.jetbrains.kotlin.ir.builders.declarations.addBackingField
import org.jetbrains.kotlin.ir.builders.declarations.addGetter
import org.jetbrains.kotlin.ir.builders.declarations.buildField
import org.jetbrains.kotlin.ir.builders.declarations.buildProperty
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin.Companion.ARGUMENTS_REORDERING_FOR_CALL
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.impl.IrAnonymousInitializerSymbolImpl
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrTransformer
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.utils.addToStdlib.getOrSetIfNull

private var IrEnumEntry.entryGetter: IrSimpleFunction? by irAttribute(copyByDefault = false)

internal class EnumsSupport(private val irFactory: IrFactory) {
    /**
     * The getter of the static property that holds [entry].
     * It is created on demand, because a usage can be lowered before the enum class itself (e.g., in another file or module).
     */
    fun getEntryGetter(entry: IrEnumEntry): IrSimpleFunction = entry::entryGetter.getOrSetIfNull {
        val enumClass = entry.parentAsClass
        irFactory.buildProperty {
            startOffset = entry.startOffset
            endOffset = entry.endOffset
            origin = DECLARATION_ORIGIN_ENUM
            name = ("ENTRY$" + entry.name.asString()).synthesizedName
        }.apply {
            parent = enumClass
            addGetter {
                startOffset = entry.startOffset
                endOffset = entry.endOffset
                origin = DECLARATION_ORIGIN_ENUM
                returnType = enumClass.defaultType
            }
        }.getter!!
    }
}

internal val DECLARATION_ORIGIN_ENUM = IrDeclarationOriginImpl("ENUM")

@PhasePrerequisites(EnumConstructorsLowering::class, NativeFunctionReferenceLowering::class)
internal class NativeEnumWhenLowering(generationState: NativeGenerationState) : EnumWhenLowering(generationState.context)

@PhasePrerequisites(EnumClassLowering::class)
internal class EnumUsageLowering(val context: NativeLoweringContext) : IrTransformer<IrBuilderWithScope?>(), FileLoweringPass {
    private val enumsSupport = context.enumsSupport

    override fun lower(irFile: IrFile) {
        visitFile(irFile, data = null)
    }

    override fun visitDeclaration(declaration: IrDeclarationBase, data: IrBuilderWithScope?): IrStatement {
        return super.visitDeclaration(declaration, context.createIrBuilder(declaration.symbol))
    }

    override fun visitGetEnumValue(expression: IrGetEnumValue, data: IrBuilderWithScope?): IrExpression {
        return data!!.at(expression).irCall(enumsSupport.getEntryGetter(expression.symbol.owner).symbol, expression.type)
    }

    override fun visitCall(expression: IrCall, data: IrBuilderWithScope?): IrExpression {
        expression.transformChildren(this, data)

        val intrinsicType = tryGetIntrinsicType(expression)
        if (intrinsicType != IntrinsicType.ENUM_VALUES && intrinsicType != IntrinsicType.ENUM_VALUE_OF && intrinsicType != IntrinsicType.ENUM_ENTRIES)
            return expression

        data!!.at(expression)

        val irClassSymbol = expression.typeArguments[0]!!.classifierOrNull as? IrClassSymbol

        if (irClassSymbol == null || irClassSymbol == context.irBuiltIns.enumClass) {
            // Either a type parameter or a type parameter erased to 'Enum'.
            return data.irCall(context.symbols.throwIllegalStateException)
        }

        val irClass = irClassSymbol.owner

        require(irClass.kind == ClassKind.ENUM_CLASS)

        fun IrClass.findStaticMethod(name: Name) = simpleFunctions().single {
            it.name == name && it.dispatchReceiverParameter == null
        }

        return when (intrinsicType) {
            IntrinsicType.ENUM_VALUES -> {
                val function = irClass.findStaticMethod(Name.identifier("values"))
                data.irCall(function)
            }
            IntrinsicType.ENUM_VALUE_OF -> {
                val function = irClass.findStaticMethod(Name.identifier("valueOf"))
                data.irCall(function).apply {
                    arguments[0] = expression.arguments[0]!!
                }
            }
            IntrinsicType.ENUM_ENTRIES -> {
                val entriesProperty = irClass.properties.singleOrNull {
                    it.name == Name.identifier("entries") && it.getter != null && it.getter!!.dispatchReceiverParameter == null
                }
                if (entriesProperty != null) {
                    data.irCall(entriesProperty.getter!!)
                } else {
                    // fallback for enums from old klibs
                    val valuesFunction = irClass.findStaticMethod(Name.identifier("values"))
                    data.irCallWithSubstitutedType(context.symbols.createEnumEntries, listOf(irClass.defaultType)).apply {
                        arguments[0] = data.irCall(valuesFunction)
                    }
                }
            }
        }
    }
}

/**
 * Each enum entry becomes a static property of the enum class:
 * * A trivial entry (only `name` and `ordinal` are set) is a constant object, thus it needs no initialization at runtime.
 * * Other entries are allocated with `createUninitializedInstance` and their constructors are called in a static initializer
 *   after all entries are allocated. Thus, an entry constructor can refer to the entries that follow it.
 *
 * `VALUES` and `ENTRIES` are static fields with separate initializers (see [hasSeparateInitializer]). Thus, they are
 * initialized only on the first access to `values()`, `valueOf()` or `entries`. If all entries are trivial, `VALUES` is a constant array.
 */
@PhasePrerequisites(EnumWhenLowering::class)
internal class EnumClassLowering(val context: NativeLoweringContext) : FileLoweringPass {
    private val enumsSupport = context.enumsSupport
    private val symbols = context.symbols
    private val irBuiltIns = context.irBuiltIns
    private val createUninitializedInstance = symbols.createUninitializedInstance
    private val createEnumEntries = symbols.createEnumEntries
    private val initInstance = symbols.initInstance

    override fun lower(irFile: IrFile) {
        irFile.transformChildrenVoid(object : IrElementTransformerVoid() {
            override fun visitClass(declaration: IrClass): IrStatement {
                declaration.transformChildrenVoid()
                if (declaration.kind == ClassKind.ENUM_CLASS)
                    EnumClassTransformer(declaration).run()
                return declaration
            }
        })
    }

    private inner class EnumClassTransformer(val irClass: IrClass) {

        fun run() {
            val enumEntries = removeEnumEntries()
            val entryFields = defineEntryProperties(enumEntries)
            val valuesType = irBuiltIns.arrayClass.typeWith(irClass.defaultType)
            val sortedEntries = enumEntries.sortedBy { it.name }
            val entryConstants = sortedEntries.map { entryFields[it]!!.initializer!!.expression as? IrConstantValue }
            val valuesField = if (entryConstants.all { it != null }) {
                // Codegen merges the copies of the entry constants with the original ones.
                defineStaticField("VALUES", valuesType, hasSeparateInitializer = false) {
                    irConstantArray(valuesType, entryConstants.map { it!!.deepCopyWithSymbols() })
                }
            } else {
                defineStaticField("VALUES", valuesType, hasSeparateInitializer = true) {
                    this@EnumClassLowering.context.createArrayOfExpression(
                            startOffset, endOffset,
                            irClass.defaultType,
                            sortedEntries.map { irGetField(null, entryFields[it]!!) }
                    )
                }
            }
            // This runs only once, thus smaller code is better than a faster initialization.
            val entriesField = defineStaticField("ENTRIES", symbols.enumEntriesInterface.typeWith(irClass.defaultType), hasSeparateInitializer = true) {
                irCallWithSubstitutedType(createEnumEntries, listOf(irClass.defaultType)).apply {
                    arguments[0] = irCallWithSubstitutedType(symbols.valuesForEnum, listOf(irClass.defaultType)).apply {
                        arguments[0] = irGetField(null, valuesField)
                    }
                }
            }
            lowerSyntheticBodies(valuesField, entriesField)
            defineEntriesInitializer(enumEntries, entryFields)
        }

        private fun removeEnumEntries(): List<IrEnumEntry> {
            val enumEntries = mutableListOf<IrEnumEntry>()
            irClass.declarations.transformFlat { declaration ->
                when (declaration) {
                    is IrEnumEntry -> {
                        enumEntries.add(declaration)
                        val correspondingClass = declaration.correspondingClass
                        declaration.correspondingClass = null
                        listOfNotNull(correspondingClass)
                    }

                    else -> null
                }
            }
            return enumEntries
        }

        private fun IrEnumEntry.constructorCall(): IrConstructorCall {
            val initializer = initializerExpression?.expression
            return when {
                initializer is IrConstructorCall -> initializer
                initializer is IrBlock && initializer.origin == ARGUMENTS_REORDERING_FOR_CALL -> initializer.statements.last() as IrConstructorCall
                else -> error("Unexpected initializer: ${initializer?.render()}")
            }
        }

        /**
         * A trivial entry is initialized with an [IrConstantObject]: all constructor arguments are constants,
         * and the constructor only stores them into the fields.
         * The type of each constant must be the type of its parameter: boxing is not applied to the arguments of [IrConstantObject].
         */
        private fun IrEnumEntry.isTrivial(): Boolean {
            val initializer = initializerExpression?.expression as? IrConstructorCall ?: return false
            val constructor = initializer.symbol.owner
            if (!constructor.isTrivialEnumConstructor) return false
            return constructor.parameters.all {
                val argument = initializer.arguments[it.indexInParameters]
                argument is IrConst && argument.type == it.type
            }
        }

        private fun defineEntryProperties(enumEntries: List<IrEnumEntry>): Map<IrEnumEntry, IrField> {
            val properties = mutableListOf<IrProperty>()
            val fields = enumEntries.associateWith { entry ->
                val getter = enumsSupport.getEntryGetter(entry)
                val property = getter.correspondingPropertySymbol!!.owner
                properties += property
                val field = property.addBackingField {
                    startOffset = entry.startOffset
                    endOffset = entry.endOffset
                    origin = DECLARATION_ORIGIN_ENUM
                    type = irClass.defaultType
                    visibility = DescriptorVisibilities.PRIVATE
                    isFinal = true
                    isStatic = true
                }
                val builder = context.createIrBuilder(field.symbol, entry.startOffset, entry.endOffset)
                val initializer = if (entry.isTrivial()) {
                    val constructorCall = entry.constructorCall()
                    builder.irConstantObject(
                            constructorCall.symbol,
                            constructorCall.arguments.map { builder.irConstantPrimitive(it as IrConst) }
                    )
                } else {
                    val entryClass = entry.constructorCall().symbol.owner.constructedClass
                    builder.irCallWithSubstitutedType(createUninitializedInstance, listOf(entryClass.defaultType))
                }
                field.initializer = builder.irExprBody(initializer)
                getter.body = context.createIrBuilder(getter.symbol, entry.startOffset, entry.endOffset).irBlockBody {
                    +irReturn(irGetField(null, field))
                }
                field
            }
            // Entries must be initialized before other static declarations of the class (e.g., the companion object).
            irClass.declarations.addAll(0, properties)
            return fields
        }

        private fun defineEntriesInitializer(enumEntries: List<IrEnumEntry>, entryFields: Map<IrEnumEntry, IrField>) {
            val nonTrivialEntries = enumEntries.filterNot { entryFields[it]!!.initializer!!.expression is IrConstantValue }
            if (nonTrivialEntries.isEmpty()) return
            val initializer = context.irFactory.createAnonymousInitializer(
                    irClass.startOffset, irClass.endOffset, DECLARATION_ORIGIN_ENUM, IrAnonymousInitializerSymbolImpl(), isStatic = true
            )
            initializer.parent = irClass
            initializer.body = context.createIrBuilder(initializer.symbol, irClass.startOffset, irClass.endOffset).irBlockBody {
                for (entry in nonTrivialEntries) {
                    val instance = irGetField(null, entryFields[entry]!!)
                    val entryInitializer = entry.initializerExpression!!.expression
                    when {
                        entryInitializer is IrConstructorCall -> +irInitInstanceCall(instance, entryInitializer)

                        entryInitializer is IrBlock && entryInitializer.origin == ARGUMENTS_REORDERING_FOR_CALL -> {
                            val statements = entryInitializer.statements
                            val constructorCall = statements.last() as IrConstructorCall
                            statements[statements.lastIndex] = irInitInstanceCall(instance, constructorCall)
                            entryInitializer.type = irBuiltIns.unitType
                            +entryInitializer
                        }

                        else -> error("Unexpected initializer: ${entryInitializer.render()}")
                    }
                }
            }
            initializer.body.setDeclarationsParent(irClass)
            irClass.declarations.add(entryFields.size, initializer)
        }

        private fun IrBuilderWithScope.irInitInstanceCall(instance: IrExpression, constructor: IrConstructorCall): IrCall =
                irCall(initInstance).apply {
                    arguments[0] = instance
                    arguments[1] = constructor
                }

        /**
         * A separate initializer runs after the initializer of the enum class. Thus, it can read the entry fields directly.
         * If the enum class is being initialized by the same thread (e.g., `values()` is called from the companion object initializer),
         * the entry fields are already set.
         */
        private fun defineStaticField(
                name: String,
                type: IrType,
                hasSeparateInitializer: Boolean,
                initializer: IrBuilderWithScope.() -> IrExpression,
        ): IrField {
            val field = context.irFactory.buildField {
                startOffset = irClass.startOffset
                endOffset = irClass.endOffset
                origin = DECLARATION_ORIGIN_ENUM
                this.name = name.synthesizedName
                this.type = type
                visibility = DescriptorVisibilities.PRIVATE
                isFinal = true
                isStatic = true
            }.apply {
                parent = irClass
            }
            field.hasSeparateInitializer = hasSeparateInitializer
            field.initializer = context.createIrBuilder(field.symbol, irClass.startOffset, irClass.endOffset).run {
                irExprBody(initializer())
            }
            irClass.declarations += field
            return field
        }

        private fun lowerSyntheticBodies(valuesField: IrField, entriesField: IrField) {
            irClass.simpleFunctions().forEach { declaration ->
                val body = declaration.body
                if (body is IrSyntheticBody) {
                    declaration.body = when (body.kind) {
                        IrSyntheticBodyKind.ENUM_VALUEOF -> context.createIrBuilder(declaration.symbol).irBlockBody(declaration) {
                            +irReturn(irCallWithSubstitutedType(symbols.valueOfForEnum, listOf(irClass.defaultType)).apply {
                                arguments[0] = irGet(declaration.parameters[0])
                                arguments[1] = irGetField(null, valuesField)
                            })
                        }

                        IrSyntheticBodyKind.ENUM_VALUES -> context.createIrBuilder(declaration.symbol).irBlockBody(declaration) {
                            +irReturn(irCallWithSubstitutedType(symbols.valuesForEnum, listOf(irClass.defaultType)).apply {
                                arguments[0] = irGetField(null, valuesField)
                            })
                        }

                        IrSyntheticBodyKind.ENUM_ENTRIES -> context.createIrBuilder(declaration.symbol).irBlockBody(declaration) {
                            +irReturn(irGetField(null, entriesField))
                        }
                    }
                }
            }
        }
    }
}
