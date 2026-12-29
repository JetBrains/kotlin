/*
 * Copyright 2010-2021 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

package org.jetbrains.kotlin.backend.konan.lower

import org.jetbrains.kotlin.backend.common.FileLoweringPass
import org.jetbrains.kotlin.backend.common.lower.ExpressionBodyTransformer
import org.jetbrains.kotlin.backend.common.lower.createIrBuilder
import org.jetbrains.kotlin.backend.common.phaser.PhasePrerequisites
import org.jetbrains.kotlin.backend.common.serialization.kotlinLibrary
import org.jetbrains.kotlin.backend.konan.*
import org.jetbrains.kotlin.backend.konan.binaryTypeIsReference
import org.jetbrains.kotlin.backend.konan.ir.getSuperClassNotAny
import org.jetbrains.kotlin.backend.konan.llvm.FieldStorageKind
import org.jetbrains.kotlin.backend.konan.llvm.storageKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.builders.irCall
import org.jetbrains.kotlin.ir.builders.irBlock
import org.jetbrains.kotlin.ir.builders.irSetField
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.irFlag
import org.jetbrains.kotlin.ir.objcinterop.isExternalObjCClass
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrFieldSymbol
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.classOrFail
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.library.newCompanionInitializationEnabled
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.utils.addToStdlib.getOrSetIfNull
import org.jetbrains.kotlin.utils.addToStdlib.runIf
import org.jetbrains.kotlin.utils.addToStdlib.takeIfNotEmpty

internal object StaticInitializersOrigins {
    internal val STATIC_GLOBAL_INITIALIZER by IrDeclarationOriginImpl.Synthetic
    internal val STATIC_THREAD_LOCAL_INITIALIZER by IrDeclarationOriginImpl.Synthetic
    internal val STATIC_STANDALONE_THREAD_LOCAL_INITIALIZER by IrDeclarationOriginImpl.Synthetic

    internal val EAGER_STATIC_GLOBAL_INITIALIZER by IrDeclarationOriginImpl.Synthetic

    internal val STATIC_FIELD_GLOBAL_INITIALIZER by IrDeclarationOriginImpl.Synthetic
    internal val EAGER_STATIC_THREAD_LOCAL_INITIALIZER by IrDeclarationOriginImpl.Synthetic

    internal val INITIALIZE_GLOBAL_FIELD by IrStatementOriginImpl
    internal val INITIALIZE_THREAD_LOCAL_FIELD by IrStatementOriginImpl
}

internal val IrFunction.isGlobalStaticInitializer: Boolean
    get() = origin == StaticInitializersOrigins.STATIC_GLOBAL_INITIALIZER
internal val IrFunction.isThreadLocalStaticInitializer: Boolean
    get() = origin == StaticInitializersOrigins.STATIC_THREAD_LOCAL_INITIALIZER
            || origin == StaticInitializersOrigins.STATIC_STANDALONE_THREAD_LOCAL_INITIALIZER
internal val IrFunction.isLazyStaticInitializer: Boolean
    get() = isGlobalStaticInitializer || isThreadLocalStaticInitializer

internal val IrFunction.isFieldStaticInitializer: Boolean
    get() = origin == StaticInitializersOrigins.STATIC_FIELD_GLOBAL_INITIALIZER

internal val IrFunction.isEagerStaticInitializer: Boolean
    get() = origin == StaticInitializersOrigins.EAGER_STATIC_GLOBAL_INITIALIZER
            || origin == StaticInitializersOrigins.EAGER_STATIC_THREAD_LOCAL_INITIALIZER


internal fun ConfigChecks.shouldBeInitializedEagerly(irField: IrField): Boolean {
    if (irField.parent is IrFile || irField.correspondingPropertySymbol?.owner?.parent is IrFile) {
        if (!useLazyFileInitializers()) return true
    }
    val annotations = irField.correspondingPropertySymbol?.owner?.annotations ?: irField.annotations
    return annotations.hasAnnotation(KonanFqNames.eagerInitialization)
}

/**
 * The static field is not initialized together with the other static fields of its container.
 * It has its own initializer, that runs on the first access to the field, after the initializer of the container.
 * Only functions of the container can access such a field.
 */
internal var IrField.hasSeparateInitializer: Boolean by irFlag(copyByDefault = false)

internal var IrClass.clinitTriggerFunction: IrSimpleFunctionSymbol? by irAttribute(copyByDefault = false)

internal class ClassInitInfo(
        val globalInitFunction: IrSimpleFunctionSymbol?,
        val threadLocalInitFunction: IrSimpleFunctionSymbol?,
        val hasOwnGlobalInitializers: Boolean,
        val hasOwnThreadLocalInitializers: Boolean,
        val superClassesToInitialize: List<IrClassSymbol>,
)

internal var IrClass.classInitInfo: ClassInitInfo? by irAttribute(copyByDefault = false)

/**
 * A list of static object fields, that become available after the initializer function runs.
 *
 * Only present on functions with origins from [StaticInitializersOrigins]. But maybe absent from those, if the list is empty.
 *
 * **NOTE**: Static primitive fields are currently absent from this list to keep the list smaller and to avoid generating
 *           some initializers; primitive fields do not need to be specially registered before accessing them, so it's okay.
 *
 * The contract: [IrFieldSymbol] from this attribute must not be accessed in the whole program in any way before the function starts executing.
 */
internal var IrSimpleFunction.initializedGlobals: List<IrFieldSymbol>? by irAttribute(copyByDefault = false)

@PhasePrerequisites(ExpressionBodyTransformer::class)
internal class StaticInitializersLowering(generationState: NativeGenerationState) : FileLoweringPass {
    private val context = generationState.context

    override fun lower(irFile: IrFile) {
        irFile.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                element.acceptChildrenVoid(this)
            }
            override fun visitFile(declaration: IrFile) {
                processDeclarationContainter(declaration)
                declaration.acceptChildrenVoid(this)
            }
            override fun visitClass(declaration: IrClass) {
                declaration.addChild(declaration.getClinitTriggerFunction().owner.apply {
                    body = context.irFactory.createBlockBody(SYNTHETIC_OFFSET, SYNTHETIC_OFFSET)
                })
                processDeclarationContainter(declaration)
                declaration.acceptChildrenVoid(this)
            }
        })
    }

    /**
     * A static method to trigger class initialization:
     * * the regular rules of this lowering will insert calls to the actual initializers inside the body
     * * initializers of other classes will emit calls to this trigger, when needed
     * * [StaticInitializersCleanup] removes the trigger if the class has nothing to initialize
     */
    private fun IrClass.getClinitTriggerFunction() = ::clinitTriggerFunction.getOrSetIfNull {
        context.irFactory.buildFun {
            name = Name.identifier($$"$clinit_trigger")
            visibility = DescriptorVisibilities.PUBLIC
            returnType = context.irBuiltIns.unitType
        }.apply {
            parent = this@getClinitTriggerFunction
        }.symbol
    }

    private fun IrStatement.isConst(): Boolean = when (this) {
        is IrConst, is IrConstantValue -> true
        is IrBlock -> {
            if (statements.isEmpty())
                true
            else {
                // This might happen after the local declarations lowering where local declarations are replaced with an empty composite.
                statements.take(statements.size - 1).all { it is IrComposite && it.statements.isEmpty() }
                        && statements.last().isConst()
            }
        }
        else -> false
    }

    private fun processDeclarationContainter(container: IrDeclarationContainer) {
        // Each list is a pair of an optional `IrField` and an optional `IrExpression`. `null to null` is invalid, other combinations:
        // * `field to expr`: initializing a `field` with an `expr`
        // * `field to null`: the `field` does not have an initializer, but it belongs to the current scope (skipped for primitive fields as an optimization)
        // * `null to expr`: calling another static initializer (e.g. `companion` calling `super.companion`)
        val threadLocalInitializers = mutableListOf<Pair<IrField?, IrExpression?>>()
        val globalInitializers = mutableListOf<Pair<IrField?, IrExpression?>>()
        val eagerThreadLocalInitializers = mutableListOf<Pair<IrField?, IrExpression?>>()
        val eagerGlobalInitializers = mutableListOf<Pair<IrField?, IrExpression?>>()

        val builder = context.irBuiltIns.createIrBuilder((container as IrSymbolOwner).symbol, SYNTHETIC_OFFSET, SYNTHETIC_OFFSET)
        val superClassesToInitialize = buildList {
            if (container is IrClass && !container.isInterface && container.moduleFragment.kotlinLibrary?.newCompanionInitializationEnabled == true) {
                // Implemented as defined in
                // https://docs.oracle.com/javase/specs/jvms/se21/html/jvms-5.html#jvms-5.5
                // Next, if C is a class rather than an interface, then let SC be its superclass and let SI1, ..., SIn be all
                // superinterfaces of C (whether direct or indirect) that declare at least one non-abstract, non-static method.
                // The order of superinterfaces is given by a recursive enumeration over the superinterface hierarchy of each interface
                // directly implemented by C. For each interface I directly implemented by C (in the order of the interfaces array of C),
                // the enumeration recurs on I's superinterfaces (in the order of the interfaces array of I) before returning I.
                // For each S in the list [ SC, SI1, ..., SIn ], if S has not yet been initialized, then recursively perform this entire
                // procedure for S. If necessary, verify and prepare S first.
                // TODO(KT-90390): consider running `+initialize` if the superclass is an ObjC class.
                container.getSuperClassNotAny()?.takeIf { !it.isExternalObjCClass() }?.let { add(it) }
                fun IrDeclaration.triggersInterfaceInitialization(): Boolean {
                    if (this !is IrOverridableDeclaration<*>) return false
                    if (isFakeOverride) return false
                    if (modality == Modality.ABSTRACT) return false
                    if (this is IrSimpleFunction && !isStatic) return true
                    if (this is IrProperty && (getter?.isStatic ?: backingField?.isStatic) != true) return true
                    return false
                }

                fun IrClass.needsInitializationAsInterface() = isInterface && declarations.any { it.triggersInterfaceInitialization() } && !isExternalObjCClass()
                val seen = mutableSetOf<IrClassSymbol>()
                fun IrClass.collectSuperInterfacesToInitialize() {
                    if (!seen.add(symbol))
                        return
                    for (superType in superTypes) {
                        val superClass = superType.classOrFail.owner
                        if (superClass.isInterface) {
                            superClass.collectSuperInterfacesToInitialize()
                        }
                    }
                    if (needsInitializationAsInterface()) {
                        add(this)
                    }
                }
                container.collectSuperInterfacesToInitialize()
            }
        }
        for (superClass in superClassesToInitialize) {
            /**
             * If the superclass is not from a cache, its file might not be lowered yet, so it's too early to know
             * if it has something to initialize. [StaticInitializersCleanup] removes the redundant calls.
             */
            val cachedFlags = context.getCachedClassInitFlags(superClass)
            val trigger = superClass.getClinitTriggerFunction()
            if (cachedFlags == null || cachedFlags.hasAnyInit) {
                // The superclass must be fully initialized before the globals of this class, including its thread-local part.
                globalInitializers.add(null to builder.irCall(trigger))
            }
            if (cachedFlags == null || cachedFlags.hasThreadLocalInit) {
                threadLocalInitializers.add(null to builder.irCall(trigger))
            }
        }
        val superGlobalInitializersCount = globalInitializers.size
        val superThreadLocalInitializersCount = threadLocalInitializers.size
        val separateFieldInitializers = mutableListOf<Pair<IrField, IrExpression>>()

        for (declaration in container.declarations) {
            if (declaration is IrAnonymousInitializer && declaration.isStatic) {
                globalInitializers.add(null to builder.irBlock(resultType = context.irBuiltIns.unitType) {
                    declaration.body.statements.forEach { +it }
                })
                continue
            }
            val irField = (declaration as? IrField) ?: (declaration as? IrProperty)?.backingField
            if (irField == null || !irField.isStatic) continue
            val initializer = irField.initializer?.expression
            val isThreadLocal = irField.storageKind == FieldStorageKind.THREAD_LOCAL
            if (irField.hasSeparateInitializer) {
                require(initializer != null && !isThreadLocal && !context.shouldBeInitializedEagerly(irField)) {
                    "Unexpected field with a separate initializer: ${irField.render()}"
                }
                separateFieldInitializers += irField to builder.irSetField(
                        receiver = null,
                        field = irField,
                        value = initializer,
                        origin = StaticInitializersOrigins.INITIALIZE_GLOBAL_FIELD
                )
                irField.initializer = null
                continue
            }
            /**
             * Optimization: initialize constantly to avoid runtime checks if possible.
             *
             * To do it, we need to know initializer in compile time, and the field must be
             * safe to be ignored by garbage collector.
             *
             * The latter is the case if it's either a final field initialized by constant or
             * a field of a primitive type.
             *
             * Potentially, we could use this optimization for final thread-local fields initialized
             * by constants, but it's not supported in code generation, and it's not clear why you would
             * have such a field.
             */
            if (initializer?.isConst() == true && !isThreadLocal) {
                if (!irField.type.binaryTypeIsReference() || irField.isFinal) {
                    continue
                }
            }
            // Optimization: if a field is a primitive and doesn't have an initializer, we won't need to register it.
            // This might help skipping generation of some static initializers, thus generating less work for the following stages.
            if (initializer == null && !irField.type.binaryTypeIsReference()) {
                continue
            }
            val isEager = context.shouldBeInitializedEagerly(irField)
            val initializers = when (isThreadLocal) {
                false if isEager -> eagerGlobalInitializers
                true if isEager -> eagerThreadLocalInitializers
                false -> globalInitializers
                true -> threadLocalInitializers
            }
            val expr = initializer?.let {
                builder.irSetField(
                        receiver = null,
                        field = irField,
                        value = it,
                        origin = if (isThreadLocal) StaticInitializersOrigins.INITIALIZE_THREAD_LOCAL_FIELD else StaticInitializersOrigins.INITIALIZE_GLOBAL_FIELD
                )
            }
            initializers.add(irField to expr)
            irField.initializer = null
        }

        container.declarations.removeAll { it is IrAnonymousInitializer && it.isStatic }

        val fieldInitFunctions = separateFieldInitializers.associate { initializer ->
            initializer.first to buildInitFunction(
                    container = container,
                    name = $$"$init_" + initializer.first.name.asString(),
                    origin = StaticInitializersOrigins.STATIC_FIELD_GLOBAL_INITIALIZER,
                    initializers = listOf(initializer)
            )
        }

        val globalInitFunction = runIf(globalInitializers.isNotEmpty()) {
            buildInitFunction(
                    container = container,
                    name = $$"$init_global",
                    origin = StaticInitializersOrigins.STATIC_GLOBAL_INITIALIZER,
                    initializers = globalInitializers
            )
        }
        val threadLocalInitFunction = runIf(threadLocalInitializers.isNotEmpty()) {
            buildInitFunction(
                    container = container,
                    name = $$"$init_thread_local",
                    origin = when {
                        globalInitializers.isNotEmpty() -> StaticInitializersOrigins.STATIC_THREAD_LOCAL_INITIALIZER
                        else -> StaticInitializersOrigins.STATIC_STANDALONE_THREAD_LOCAL_INITIALIZER
                    },
                    initializers = threadLocalInitializers
            )
        }

        runIf(eagerGlobalInitializers.isNotEmpty()) {
            buildInitFunction(
                    container = container,
                    name = $$"$init_global_eager",
                    origin = StaticInitializersOrigins.EAGER_STATIC_GLOBAL_INITIALIZER,
                    initializers = eagerGlobalInitializers
            )
        }

        runIf(eagerThreadLocalInitializers.isNotEmpty()) {
            buildInitFunction(
                    container = container,
                    name = $$"$init_thread_local_eager",
                    origin = StaticInitializersOrigins.EAGER_STATIC_THREAD_LOCAL_INITIALIZER,
                    initializers = eagerThreadLocalInitializers
            )
        }

        if (container is IrClass) {
            container.classInitInfo = ClassInitInfo(
                    globalInitFunction?.symbol,
                    threadLocalInitFunction?.symbol,
                    hasOwnGlobalInitializers = globalInitializers.size > superGlobalInitializersCount,
                    hasOwnThreadLocalInitializers = threadLocalInitializers.size > superThreadLocalInitializersCount,
                    superClassesToInitialize.map { it.symbol },
            )
        }

        // The calls to the container initializers are inserted at the start of the functions below.
        // Thus, the container is initialized before a field initializer runs, and the field initializer can read its static fields.
        // A field initializer can also read the other fields with separate initializers.
        if (fieldInitFunctions.isNotEmpty()) {
            for (function in container.simpleFunctions()) {
                if (function.isLazyStaticInitializer || function.isEagerStaticInitializer) continue
                function.initializeFieldsBeforeReads(fieldInitFunctions)
            }
        }

        if (globalInitFunction == null && threadLocalInitFunction == null) return

        fun IrFunction.addInitializersCall() {
            val body = body ?: return
            val statements = (body as IrBlockBody).statements
            context.createIrBuilder(symbol, this.startOffset, this.startOffset).run {
                // The order of calling initializers: first global, then thread-local.
                // It is ok for a thread local top level property to reference a global, but not vice versa.
                threadLocalInitFunction?.let { statements.add(0, irCall(it.symbol)) }
                globalInitFunction?.let { statements.add(0, irCall(it.symbol)) }
            }
        }

        for (function in container.simpleFunctions()) {
            if (function.dispatchReceiverParameter != null) continue // already initialized when instance was created
            if (function.origin == DECLARATION_ORIGIN_ENTRY_POINT) continue // is not really in any class
            if (function.isLazyStaticInitializer || function.isEagerStaticInitializer) continue // don't initialize recursively
            // The caller of a field initializer initializes the container first.
            if (function.isFieldStaticInitializer) continue
            function.addInitializersCall()
        }
        if (container is IrClass) {
            for (constructor in container.constructors) {
                constructor.addInitializersCall()
            }
        }
    }

    private fun IrFunction.initializeFieldsBeforeReads(fieldInitFunctions: Map<IrField, IrSimpleFunction>) {
        val function = this
        transformChildrenVoid(object : IrElementTransformerVoid() {
            override fun visitGetField(expression: IrGetField): IrExpression {
                expression.transformChildrenVoid()
                val fieldInitFunction = fieldInitFunctions[expression.symbol.owner] ?: return expression
                return context.createIrBuilder(function.symbol, expression.startOffset, expression.endOffset).irBlock(resultType = expression.type) {
                    +irCall(fieldInitFunction.symbol)
                    +expression
                }
            }
        })
    }

    private fun buildInitFunction(
            container: IrDeclarationContainer,
            name: String,
            origin: IrDeclarationOrigin,
            initializers: List<Pair<IrField?, IrExpression?>>
    ) = context.irFactory.buildFun {
        startOffset = SYNTHETIC_OFFSET
        endOffset = SYNTHETIC_OFFSET
        this.origin = origin
        // File name is added to avoid having same-named top-level private functions in the same package.
        // While llvm handles it by adding suffix automatically, it still leads to less predictable binaries.
        // With adding container.name to name, it would clash only if you have the same file name in the same package,
        // which is a much less common case, because it doesn't work on jvm.
        // For classes, it's not necessary, as the class fqname would be added to the mangled function name anyway
        this.name = if (container is IrFile) Name.identifier(name + '$' + container.name) else Name.identifier(name)
        visibility = DescriptorVisibilities.PRIVATE
        returnType = context.irBuiltIns.unitType
    }.apply {
        parent = container
        // Even if the statements below is empty, we want to create the empty body; during code generation, we might want
        // to add something to this body (e.g. by reading from initializedGlobals)
        body = context.irFactory.createBlockBody(startOffset, endOffset, initializers.mapNotNull { it.second })
                .setDeclarationsParent(this)
        container.declarations.add(0, this)
        initializedGlobals = initializers
                .mapNotNull { it.first }
                .filter { it.type.binaryTypeIsReference() }
                .map { it.symbol }
                .takeIfNotEmpty()
    }

}
