/*
 * Copyright 2010-2016 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.jetbrains.kotlin.kapt.stubs

import com.sun.tools.javac.code.Flags
import com.sun.tools.javac.code.Source
import com.sun.tools.javac.parser.Tokens
import com.sun.tools.javac.tree.TreeMaker
import com.sun.tools.javac.util.Context
import kotlinx.kapt.KaptIgnored
import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.backend.jvm.JvmLoweredDeclarationOrigin
import org.jetbrains.kotlin.backend.jvm.ir.fileParent
import org.jetbrains.kotlin.backend.jvm.mapping.MethodSignatureMapper
import org.jetbrains.kotlin.builtins.PrimitiveType
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.builtins.functions.isBuiltin
import org.jetbrains.kotlin.builtins.jvm.JavaToKotlinClassMap
import org.jetbrains.kotlin.codegen.AsmUtil
import org.jetbrains.kotlin.codegen.coroutines.SUSPEND_FUNCTION_COMPLETION_PARAMETER_NAME
import org.jetbrains.kotlin.codegen.signature.BothSignatureWriter
import org.jetbrains.kotlin.config.JVMConfigurationKeys
import org.jetbrains.kotlin.config.JvmTarget
import org.jetbrains.kotlin.config.LanguageVersion
import org.jetbrains.kotlin.config.isJvmTargetValhallaCompatible
import org.jetbrains.kotlin.constant.*
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.fir.*
import org.jetbrains.kotlin.fir.analysis.checkers.classKind
import org.jetbrains.kotlin.fir.backend.FirAnnotationSourceElement
import org.jetbrains.kotlin.fir.backend.FirMetadataSource
import org.jetbrains.kotlin.KtRealSourceElementKind
import org.jetbrains.kotlin.codegen.coroutines.CONTINUATION_ASM_TYPE
import org.jetbrains.kotlin.fir.declarations.utils.isLocal
import org.jetbrains.kotlin.fir.declarations.utils.correspondingValueParameterFromPrimaryConstructor
import org.jetbrains.kotlin.fir.resolve.toClassSymbol
import org.jetbrains.kotlin.kapt.util.superTypeCallEntryRanges
import org.jetbrains.kotlin.fir.syntax.syntaxComponent
import org.jetbrains.kotlin.resolve.jvm.JvmClassName
import org.jetbrains.kotlin.fir.backend.jvm.FirJvmTypeMapper
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.expressions.*
import org.jetbrains.kotlin.fir.expressions.impl.FirResolvedArgumentList
import org.jetbrains.kotlin.fir.references.impl.FirPropertyFromParameterResolvedNamedReference
import org.jetbrains.kotlin.fir.references.resolved
import org.jetbrains.kotlin.fir.references.toResolvedConstructorSymbol
import org.jetbrains.kotlin.fir.references.toResolvedEnumEntrySymbol
import org.jetbrains.kotlin.fir.resolve.diagnostics.ConeUnresolvedError
import org.jetbrains.kotlin.fir.resolve.diagnostics.ConeUnresolvedNameError
import org.jetbrains.kotlin.fir.resolve.forEachExpandedType
import org.jetbrains.kotlin.fir.resolve.fullyExpandedType
import org.jetbrains.kotlin.fir.resolve.providers.firProvider
import org.jetbrains.kotlin.fir.resolve.providers.symbolProvider
import org.jetbrains.kotlin.fir.resolve.substitution.AbstractConeSubstitutor
import org.jetbrains.kotlin.fir.resolve.transformers.PackageResolutionResult
import org.jetbrains.kotlin.fir.resolve.transformers.body.resolve.FirArrayOfCallTransformer
import org.jetbrains.kotlin.fir.resolve.transformers.resolveToPackageOrClass
import org.jetbrains.kotlin.fir.scopes.impl.declaredMemberScope
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirFieldSymbol
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.UNDEFINED_OFFSET
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.IrAnnotation
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.kapt.KaptContextForStubGeneration
import org.jetbrains.kotlin.kapt.base.*
import org.jetbrains.kotlin.kapt.base.javac.kaptError
import org.jetbrains.kotlin.kapt.base.javac.reportKaptError
import org.jetbrains.kotlin.kapt.base.stubs.KaptStubLineInformation
import org.jetbrains.kotlin.kapt.base.stubs.KotlinPosition
import org.jetbrains.kotlin.kapt.javac.KaptTreeMaker
import org.jetbrains.kotlin.kapt.stubs.SignatureParser.ClassGenericSignature
import org.jetbrains.kotlin.kapt.util.*
import org.jetbrains.kotlin.load.java.JvmAbi
import org.jetbrains.kotlin.load.kotlin.ACC_IDENTITY
import org.jetbrains.kotlin.load.kotlin.TypeMappingMode
import org.jetbrains.kotlin.name.*
import org.jetbrains.kotlin.resolve.jvm.JvmPrimitiveType
import org.jetbrains.kotlin.types.AbstractTypeMapper.processGenericArguments
import org.jetbrains.kotlin.types.ConstantValueKind
import org.jetbrains.kotlin.types.TypeSystemCommonBackendContext
import org.jetbrains.kotlin.types.Variance
import org.jetbrains.kotlin.types.model.KotlinTypeMarker
import org.jetbrains.kotlin.util.ArrayLiteralResolution
import org.jetbrains.org.objectweb.asm.Opcodes
import org.jetbrains.org.objectweb.asm.Type
import org.jetbrains.org.objectweb.asm.TypePath
import org.jetbrains.org.objectweb.asm.TypeReference
import org.jetbrains.org.objectweb.asm.signature.SignatureReader
import org.jetbrains.org.objectweb.asm.signature.SignatureVisitor
import org.jetbrains.org.objectweb.asm.tree.*
import java.io.File
import java.lang.Deprecated
import java.util.*
import javax.lang.model.element.ElementKind
import kotlin.collections.emptyList

abstract class KaptStubConverter(val kaptContext: KaptContextForStubGeneration, val generateNonExistentClass: Boolean) {
    internal companion object {
        val NON_EXISTENT_CLASS_NAME = FqName("error.NonExistentClass")

        fun create(kaptContext: KaptContextForStubGeneration, generateNonExistentClass: Boolean): KaptStubConverter =
            when (kaptContext.options.stubGenerationScheme) {
                StubGenerationScheme.JTREE -> KaptStubJTreeConverter(kaptContext, generateNonExistentClass)
                StubGenerationScheme.DIRECT -> KaptStubDirectConverter(kaptContext, generateNonExistentClass)
            }
    }

    abstract fun convert(): List<KaptStub>

    abstract class KaptStub(
        private val kaptMetadata: ByteArray? = null,
    ) {
        internal abstract fun packageName(): String

        internal abstract fun simpleClassName(): String

        internal abstract fun sourceFileName(): String

        abstract fun getText(context: Context): String

        fun metadataToWrite(forSource: File): Pair<File, ByteArray>? {
            if (kaptMetadata == null) return null

            val metadataFile = File(
                forSource.parentFile,
                forSource.nameWithoutExtension + KaptStubLineInformation.KAPT_METADATA_EXTENSION
            )

            return metadataFile to kaptMetadata
        }

        fun writeMetadataIfNeeded(forSource: File, report: ((File) -> Unit)? = null) {
            val [metadataFile, metadata] = metadataToWrite(forSource) ?: return

            report?.invoke(metadataFile)
            metadataFile.writeBytes(metadata)
        }
    }

}

abstract class ParameterizedKaptStubConverter<
        Element,
        Expression : Element,
        Statement : Element,
        ClassDecl : Statement,
        VariableDecl : Statement,
        Annotation : Expression,
        TypeParameter : Element,
        MethodDecl : Element,
        Modifiers : Element,
        Block : Statement,
        >(
    kaptContext: KaptContextForStubGeneration,
    generateNonExistentClass: Boolean,
) :
    KaptStubConverter(kaptContext, generateNonExistentClass) {

    internal companion object {
        private const val VISIBILITY_MODIFIERS = (Opcodes.ACC_PUBLIC or Opcodes.ACC_PRIVATE or Opcodes.ACC_PROTECTED).toLong()
        private const val MODALITY_MODIFIERS = (Opcodes.ACC_FINAL or Opcodes.ACC_ABSTRACT).toLong()

        private const val CLASS_MODIFIERS = VISIBILITY_MODIFIERS or MODALITY_MODIFIERS or
                (Opcodes.ACC_DEPRECATED or Opcodes.ACC_INTERFACE or Opcodes.ACC_ANNOTATION or Opcodes.ACC_ENUM or Opcodes.ACC_STATIC).toLong()

        private const val METHOD_MODIFIERS = VISIBILITY_MODIFIERS or MODALITY_MODIFIERS or
                (Opcodes.ACC_DEPRECATED or Opcodes.ACC_SYNCHRONIZED or Opcodes.ACC_NATIVE or Opcodes.ACC_STATIC or Opcodes.ACC_STRICT).toLong()

        private const val FIELD_MODIFIERS = VISIBILITY_MODIFIERS or MODALITY_MODIFIERS or
                (Opcodes.ACC_VOLATILE or Opcodes.ACC_TRANSIENT or Opcodes.ACC_ENUM or Opcodes.ACC_STATIC).toLong()

        private const val PARAMETER_MODIFIERS = FIELD_MODIFIERS or Flags.PARAMETER or Flags.VARARGS or Opcodes.ACC_FINAL.toLong()

        private val BLACKLISTED_ANNOTATIONS = listOf(
            "java.lang.Deprecated", "kotlin.Deprecated", // Deprecated annotations
            "java.lang.Synthetic",
            "synthetic.kotlin.jvm.GeneratedByJvmOverloads" // kapt3-related annotation for marking JvmOverloads-generated methods
        )

        private val KOTLIN_METADATA_ANNOTATION = Metadata::class.java.name

        private val JAVA_KEYWORD_FILTER_REGEX = "[a-z]+".toRegex()

        @Suppress("UselessCallOnNotNull") // nullable toString(), KT-27724
        private val JAVA_KEYWORDS = Tokens.TokenKind.entries
            .filter { JAVA_KEYWORD_FILTER_REGEX.matches(it.toString().orEmpty()) }
            .mapTo(hashSetOf(), Any::toString)
    }

    private val correctErrorTypes = kaptContext.options[KaptFlag.CORRECT_ERROR_TYPES]

    /** How many types the error type correction has replaced so far. */
    internal var correctedTypeCount = 0
        private set

    private val strictMode = kaptContext.options[KaptFlag.STRICT]
    private val stripMetadata = kaptContext.options[KaptFlag.STRIP_METADATA]

    /**
     * The javac flag of a value class (JEP 401), or `0` if no stub declares a value class: see [computeValueClassFlag].
     */
    protected val valueClassFlag: Long = computeValueClassFlag()

    /**
     * Value classes are declared in the stubs only if both sides have them:
     * - the class files of the module, so the class files of the JVM target of the compilation with its JVM preview features. In other
     *   class files, `ACC_IDENTITY` is `ACC_SUPER`, which means nothing;
     * - javac, with its source level and with preview features enabled while they're a preview feature (as in JDK 28). javac is asked
     *   instead of checking the JDK version or the `--enable-preview` option, which won't be needed once they're a final feature.
     *
     * `Flags.VALUE_CLASS`, `Source.Feature` and `Preview` are absent from the JDK 8 API kapt is compiled against, so they're used
     * reflectively; the bit of `Flags.VALUE_CLASS` means another flag in older javac versions. If the flag is present, javac has
     * `Source.Feature` and `Preview`.
     */
    private fun computeValueClassFlag(): Long {
        val configuration = kaptContext.configuration
        val jvmTarget = configuration.get(JVMConfigurationKeys.JVM_TARGET) ?: JvmTarget.DEFAULT
        if (!isJvmTargetValhallaCompatible(jvmTarget, configuration.getBoolean(JVMConfigurationKeys.ENABLE_JVM_PREVIEW))) return 0L

        val flag = try {
            Flags::class.java.getField("VALUE_CLASS").getInt(null).toLong()
        } catch (_: NoSuchFieldException) {
            return 0L
        }
        val context = kaptContext.context
        val featureClass = Class.forName("com.sun.tools.javac.code.Source\$Feature")
        val feature = featureClass.enumConstants.find { (it as Enum<*>).name == "VALUE_CLASSES" } ?: return 0L
        if (featureClass.getMethod("allowedInSource", Source::class.java).invoke(feature, Source.instance(context)) != true) return 0L

        val previewClass = Class.forName("com.sun.tools.javac.code.Preview")
        val preview = previewClass.getMethod("instance", Context::class.java).invoke(null, context)
        val isPreview = previewClass.getMethod("isPreview", featureClass).invoke(preview, feature) == true
        return if (!isPreview || previewClass.getMethod("isEnabled").invoke(preview) == true) flag else 0L
    }

    private val typeMapper = KaptTypeMapper

    val treeMaker = TreeMaker.instance(kaptContext.context) as KaptTreeMaker

    private val signatureParser = SignatureParser(this)

    private val importsFromRoot by lazy(::collectImportsFromRootPackage)

    private val compiledClassByName = kaptContext.compiledClassByName

    private var done = false

    internal val firJvmTypeMapper: FirJvmTypeMapper? = kaptContext.firSession?.let(::FirJvmTypeMapper)

    private val irTypeSystem = IrTypeSystemContextImpl(kaptContext.irBuiltIns)

    private val legacyFunctionTypeKindProjector: LegacyFunctionTypeKindProjector? =
        kaptContext.firSession?.let(::LegacyFunctionTypeKindProjector)

    internal fun projectLegacyFunctionTypeKindsIfNeeded(
        typeRef: FirTypeRef?,
        typeMappingMode: TypeMappingMode,
        typeAnnotations: List<Pair<TypePath?, Annotation>>,
        isVararg: Boolean,
    ): Expression? {
        val firType = typeRef?.coneTypeOrNull ?: return null
        val projectedType = legacyFunctionTypeKindProjector?.projectIfNeeded(firType) ?: return null
        return convertFirType(projectedType, typeMappingMode, typeAnnotations, isVararg)
    }

    internal fun convertFirType(
        type: ConeKotlinType,
        typeMappingMode: TypeMappingMode,
        typeAnnotations: List<Pair<TypePath?, Annotation>>,
        isVararg: Boolean,
    ): Expression? {
        val typeMapper = firJvmTypeMapper ?: return null
        val signatureWriter = BothSignatureWriter(BothSignatureWriter.Mode.TYPE)
        val asmType: Type = typeMapper.mapType(type, typeMappingMode, signatureWriter)
        val signature = signatureWriter.makeJavaGenericSignature()
        return parseTypeSignatureOrUseAsmType(signature, asmType, typeAnnotations, isVararg)
    }

    private fun parseTypeSignatureOrUseAsmType(
        signature: String?,
        asmType: Type,
        typeAnnotations: List<Pair<TypePath?, Annotation>>,
        isVararg: Boolean,
    ): Expression =
        if (signature != null) {
            signatureParser.parseTypeSignature(signature, typeAnnotations, isVararg)
        } else {
            makeTypeFromAsmType(asmType, typeAnnotations, isVararg)
        }

    private fun makeTypeFromAsmType(
        asmType: Type,
        typeAnnotations: List<Pair<TypePath?, Annotation>>,
        isVararg: Boolean,
    ): Expression {
        fun TypePath?.requiresGenericSignature(): Boolean =
            this != null && (0 until length).any { index ->
                getStep(index) == TypePath.TYPE_ARGUMENT ||
                        getStep(index) == TypePath.WILDCARD_BOUND
            }

        val nonGenericTypeAnnotations = typeAnnotations.filter { [path, _] -> !path.requiresGenericSignature() }
        return when {
            nonGenericTypeAnnotations.isNotEmpty() ->
                signatureParser.parseTypeSignature(asmType.descriptor, nonGenericTypeAnnotations, isVararg)

            isVararg -> {
                check(asmType.sort == Type.ARRAY) { "A vararg parameter must have an array type" }
                makeArrayType(makeType(asmType.elementType), List(asmType.dimensions) { emptyList() }, isVararg = true)
            }

            else -> makeType(asmType)
        }
    }

    override fun convert(): List<KaptStub> {
        if (kaptContext.logger.isVerbose) {
            dumpDeclarationOrigins()
        }

        if (done) error(KaptStubConverter::class.java.simpleName + " can convert classes only once")
        done = true

        val stubs = kaptContext.compiledClasses.mapNotNullTo(mutableListOf()) { convertTopLevelClass(it) }

        if (generateNonExistentClass) {
            stubs += makeNonExistentClassStub()
        }

        return stubs
    }

    private fun dumpDeclarationOrigins() {
        kaptContext.logger.info("Declaration origins:")
        for ([key, value] in kaptContext.origins) {
            val element = when (key) {
                is ClassNode -> "class ${key.name}"
                is FieldNode -> "field ${key.name}:${key.desc}"
                is MethodNode -> "method ${key.name}${key.desc}"
                else -> key.javaClass.toString()
            }
            kaptContext.logger.info("$element -> $value")
        }
    }

    private fun convertTopLevelClass(clazz: ClassNode): KaptStub? {
        val declaration = kaptContext.origins[clazz]?.declaration ?: return null

        // Nested classes will be processed during the outer classes conversion
        if (declaration is IrClass && declaration.parent is IrClass) return null

        val lineMappings = KaptLineMappingCollector(kaptContext)

        val packageName = declaration.fileParent.packageFqName.asString()

        return makeStubForTopLevelClass(declaration, lineMappings, packageName, clazz)
    }

    protected fun findFirFile(irClass: IrDeclaration): FirFile? {
        val fromMetadata = when (val metadata = (irClass as? IrClass)?.metadata) {
            is FirMetadataSource.Class -> kaptContext.firSession?.firProvider?.getFirClassifierContainerFileIfAny(metadata.fir.symbol)
            is FirMetadataSource.File -> metadata.fir
            else -> null
        }

        return fromMetadata ?: (irClass.fileParent.metadata as? FirMetadataSource.File)?.fir
    }

    protected class ConvertedImports<E>(
        val elements: List<E>,
        val singleTypeImportBySimpleName: Map<String, String>,
    )

    protected fun convertImports(firFile: FirFile?, classSimpleName: String): ConvertedImports<Element> {
        if (!correctErrorTypes) return ConvertedImports(emptyList(), emptyMap())

        val imports = mutableListOf<Element>()
        val singleTypeImportBySimpleName = mutableMapOf<String, String>()

        val addImport = fun(fqName: FqName, isAllUnder: Boolean) {
            if (isAllUnder) {
                imports += makeStarImport(fqName)
            } else {
                if (singleTypeImportBySimpleName.putIfAbsent(fqName.shortName().asString(), fqName.asString()) == null) {
                    imports += makeSingleImport(fqName)
                }
            }
        }

        if (firFile != null) {
            convertImportsFir(firFile, classSimpleName, addImport)
        }

        return ConvertedImports(imports, singleTypeImportBySimpleName)
    }

    private fun convertImportsFir(
        file: FirFile,
        classSimpleName: String,
        addImport: (fqName: FqName, isAllUnder: Boolean) -> Unit,
    ) {
        val firSession = file.moduleData.session

        // We prefer ordinary imports over aliased ones.
        val sortedImportDirectives = file.imports.partition { it.aliasName == null }.run { first + second }

        for (importDirective in sortedImportDirectives) {
            // Qualified name should be valid Java fq-name
            val importedFqName = importDirective.importedFqName?.takeIf { it.pathSegments().size > 1 } ?: continue
            if (!isValidQualifiedName(importedFqName)) continue

            val shortName = importedFqName.shortName()
            if (shortName.asString() == classSimpleName) continue

            val isTopLevelCallable = firSession.symbolProvider.getTopLevelCallableSymbols(importedFqName.parent(), shortName).isNotEmpty()
            if (isTopLevelCallable) continue

            val resolvedParentClassId = (importDirective as? FirResolvedImport)?.resolvedParentClassId
            val importedClass = resolvedParentClassId?.let { resolveToPackageOrClass(firSession.symbolProvider, it) }
            if (importedClass is PackageResolutionResult.PackageOrClass) {
                val classSymbol = importedClass.classSymbol
                val isEnumEntry = classSymbol?.classKind == ClassKind.ENUM_CLASS
                if (isEnumEntry) continue

                if (classSymbol is FirClassSymbol<*>) {
                    if (importDirective.isAllUnder) continue
                    if (shortName in firSession.declaredMemberScope(classSymbol, null).getCallableNames()) continue
                }
            }

            addImport(importedFqName, importDirective.isAllUnder)
        }
    }

    protected data class ClassMember<E>(
        val element: E,
        val data: MemberData,
    )

    protected data class ConvertedClassWithImports<C, E>(
        val simpleName: String,
        val classDecl: C,
        val imports: List<E>,
    )

    protected fun convertClassWithImports(
        clazz: ClassNode,
        lineMappings: KaptLineMappingCollector,
        packageFqName: String,
        declaration: IrDeclaration,
    ): ConvertedClassWithImports<ClassDecl, Element>? {
        val simpleName = treeMaker.getSimpleName(clazz)

        // The imports are converted before the class, as the rendering of the types of the class depends on them
        // (see KaptTreeMaker.getQualifiedNameForTypeRendering)
        val convertedImports = convertImports(findFirFile(declaration), simpleName)
        val fileContext = KaptTreeMaker.FileRenderingContext(
            packageFqName,
            simpleName,
            convertedImports.singleTypeImportBySimpleName,
        )
        val [convertedSimpleName, classDecl] = treeMaker.withFileRenderingContext(fileContext) {
            convertClass(clazz, lineMappings, packageFqName)
        } ?: return null
        val synthesizedImports = fileContext.synthesizedImports.map { makeSingleImport(FqName(it)) }

        return ConvertedClassWithImports(convertedSimpleName, classDecl, convertedImports.elements + synthesizedImports)
    }

    private fun nestedSimpleNames(clazz: ClassNode, includePrivate: Boolean): Set<String> = clazz.innerClasses
        .filter { it.outerName == clazz.name && it.innerName != null && (includePrivate || it.access and Opcodes.ACC_PRIVATE == 0) }
        .mapTo(HashSet()) { it.innerName }

    private fun inheritedMemberTypeNames(clazz: ClassNode): Set<String> {
        val names = HashSet<String>()
        // Guards against cyclic hierarchies
        val visited = HashSet<String>()
        val queue = ArrayDeque<String>()
        clazz.superName?.let(queue::addLast)
        queue.addAll(clazz.interfaces)

        while (queue.isNotEmpty()) {
            val superClass = compiledClassByName[queue.removeFirst()]?.takeIf { visited.add(it.name) } ?: continue
            names += nestedSimpleNames(superClass, includePrivate = false)
            superClass.superName?.let(queue::addLast)
            queue.addAll(superClass.interfaces)
        }

        return names
    }

    private fun parseTypeParameterNames(signature: String?): Set<String> {
        if (signature == null || !signature.startsWith('<')) return emptySet()

        val names = HashSet<String>()
        SignatureReader(signature).accept(object : SignatureVisitor(Opcodes.API_VERSION) {
            override fun visitFormalTypeParameter(name: String) {
                names += name
            }
        })
        return names
    }

    protected fun convertClass(
        clazz: ClassNode,
        lineMappings: KaptLineMappingCollector,
        packageFqName: String,
    ): Pair<String, ClassDecl>? {
        val ownSimpleName = clazz.innerClasses.firstOrNull { it.name == clazz.name }?.innerName
            ?: clazz.name.substringAfterLast('/').substringAfterLast('$')
        val shadowingTypeNames = nestedSimpleNames(clazz, includePrivate = true) +
                parseTypeParameterNames(clazz.signature) +
                inheritedMemberTypeNames(clazz)

        return treeMaker.withTypeScope(ownSimpleName, shadowingTypeNames) {
            convertClassInScope(clazz, lineMappings, packageFqName)
        }
    }

    private fun convertClassInScope(
        clazz: ClassNode,
        lineMappings: KaptLineMappingCollector,
        packageFqName: String,
    ): Pair<String, ClassDecl>? {
        if (isSynthetic(clazz.access)) return null
        if (!checkIfValidTypeName(clazz, Type.getObjectType(clazz.name))) return null

        val declaration = kaptContext.origins[clazz]?.declaration as? IrClass ?: return null

        val flags = getClassAccessFlags(clazz, declaration)

        val isEnum = clazz.isEnum()

        val modifiers = convertModifiers(
            clazz,
            flags.toLong() or getValueClassFlag(clazz),
            if (isEnum) ElementKind.ENUM else ElementKind.CLASS,
            packageFqName, clazz.visibleAnnotations, clazz.invisibleAnnotations, declaration.annotations
        )

        val simpleName = declaration.name.asString()
        if (!isValidIdentifier(simpleName)) return null

        val recordInfo = if (supportsRecords && clazz.isRecord()) convertRecord(clazz, flags, lineMappings, packageFqName) else null
        val typeAnnotations = collectTypeAnnotations(clazz.visibleTypeAnnotations, clazz.invisibleTypeAnnotations, clazz, packageFqName)

        lineMappings.registerClass(clazz)
        val classPosition = lineMappings.getPosition(clazz)

        val genericType = classGenericSignature(clazz, typeAnnotations)

        class EnumValueData(val field: FieldNode, val innerClass: InnerClassNode?, val correspondingClass: ClassNode?)

        val enumValuesData = clazz.fields.filter { it.isEnumValue() }.map { field ->
            var foundInnerClass: InnerClassNode? = null
            var correspondingClass: ClassNode? = null

            for (innerClass in clazz.innerClasses) {
                // Class should have the same name as enum value
                if (innerClass.innerName != field.name) continue
                val classNode = compiledClassByName[innerClass.name] ?: continue

                // Super class name of the class should be our enum class
                if (classNode.superName != clazz.name) continue

                correspondingClass = classNode
                foundInnerClass = innerClass
                break
            }

            EnumValueData(field, foundInnerClass, correspondingClass)
        }

        val enumValues: List<VariableDecl> = enumValuesData.mapNotNull { data ->
            // Historically, the first available constructor is used for all values
            // First two arguments are synthetic and are dropped
            val constructorArguments = Type.getArgumentTypes(clazz.methods.firstOrNull {
                it.name == "<init>" && Type.getArgumentCount(it.desc) >= 2
            }?.desc ?: "()Z")

            val args = constructorArguments.drop(2).mapNotNull {
                convertLiteral(clazz, getDefaultValue(it))
            }

            val def = data.correspondingClass?.let { convertClass(it, lineMappings, packageFqName)?.second }
            val initializer = makeEnumValueInitializer(data.field.name, args, def)

            convertField(
                data.field, clazz, lineMappings, packageFqName, initializer
            )
        }

        val classMembers = mutableListOf<ClassMember<Element>>()
        // Instance fields of a record are its components
        clazz.fields.filter { !it.isEnumValue() && (recordInfo == null || isStatic(it.access)) && !skipsMember(it) }.forEach { fieldNode ->
            val convertedField = convertField(fieldNode, clazz, lineMappings, packageFqName) ?: return@forEach
            classMembers.add(
                ClassMember(
                    convertedField,
                    MemberData(
                        fieldNode.name,
                        fieldNode.desc,
                        lineMappings.getPosition(clazz, fieldNode),
                    ),
                )
            )
        }

        fun MethodNode.isImplicitEnumMethod() = isEnum && (
                name == "values" && desc == "()[L${clazz.name};" ||
                        name == "valueOf" && desc == "(Ljava/lang/String;)L${clazz.name};")

        clazz.methods.filter { !it.isImplicitEnumMethod() && !skipsMember(it) }.forEach { methodNode ->
            val convertedMethod =
                convertMethod(methodNode, clazz, lineMappings, packageFqName, declaration, recordInfo)
                    ?: return@forEach
            classMembers.add(
                ClassMember(
                    convertedMethod,
                    MemberData(
                        methodNode.name,
                        methodNode.desc,
                        lineMappings.getPosition(clazz, methodNode),
                    ),
                )
            )
        }

        clazz.innerClasses.forEach { innerClass ->
            if (enumValuesData.any { it.innerClass == innerClass }) return@forEach
            if (innerClass.outerName != clazz.name) return@forEach
            val innerClassNode = compiledClassByName[innerClass.name] ?: return@forEach
            val convertedClass = convertClass(innerClassNode, lineMappings, packageFqName)?.second ?: return@forEach
            classMembers.add(
                ClassMember(
                    convertedClass,
                    MemberData(
                        innerClass.name,
                        Type.getObjectType(innerClassNode.name).descriptor,
                        lineMappings.getPosition(innerClassNode),
                    ),
                )
            )
        }
        val sortedMembers =
            sortClassMembers(classMembers, classPosition) { it.data }
        val superTypes = calculateSuperTypes(clazz, genericType, declaration, typeAnnotations).let {
            // A record that cannot be written as one becomes a plain class, which cannot extend java.lang.Record
            if (supportsRecords && clazz.isRecord()) ClassSupertypes(null, it.interfaces) else it
        }
        return simpleName to makeClassDecl(
            clazz,
            simpleName,
            modifiers,
            genericType,
            superTypes,
            enumValues,
            sortedMembers,
            recordInfo?.components,
        )
    }

    private inner class RecordInfo(
        val components: List<VariableDecl>,
        val componentNames: List<String>,
        val canonicalConstructorDesc: String,
        // Java requires the canonical constructor parameters to have the component types.
        val canonicalParameterTypes: List<Expression>,
        val unannotatedComponentTypes: List<Expression>,
        // `name + desc` of the component accessors
        val accessorSignatures: Set<String>,
        // Arguments of `this(...)` in non-canonical constructors
        val delegationArguments: List<Expression>,
    )

    /** Returns `null` if the class cannot be written as a record, so it falls back to a class. */
    private fun convertRecord(
        clazz: ClassNode,
        classFlags: Int,
        lineMappings: KaptLineMappingCollector,
        packageFqName: String,
    ): RecordInfo? {
        val recordComponents = clazz.recordComponents ?: return null
        val canonicalConstructorDesc = recordComponents.joinToString("", "(", ")V") { it.descriptor }
        val canonicalConstructor = clazz.methods.find { it.name == "<init>" && it.desc == canonicalConstructorDesc } ?: return null

        // A Java record would expose more API than the class has: a canonical constructor at least as accessible as the record
        // and a public accessor per component (Kotlin omits it for a private component)
        if (accessRank(canonicalConstructor.access) < accessRank(classFlags)) return null
        val accessorSignatures = recordComponents.mapTo(hashSetOf()) { it.name + "()" + it.descriptor }
        val publicAccessors = clazz.methods.filter { isPublic(it.access) && !isStatic(it.access) }.mapTo(hashSetOf()) { it.name + it.desc }
        if (!publicAccessors.containsAll(accessorSignatures)) return null

        val fields = recordComponents.map { component ->
            clazz.fields.find { it.name == component.name && !isStatic(it.access) } ?: return null
        }

        val components = fields.map { field ->
            convertField(field, clazz, lineMappings, packageFqName, asRecordComponent = true) ?: return null
        }

        val componentTypes = fields.map { field ->
            convertFieldType(field, clazz, collectFieldTypeAnnotations(field, clazz, packageFqName))
        }
        val unannotatedComponentTypes = fields.map { convertFieldType(it, clazz, emptyList()) }

        val delegationArguments = recordComponents.mapIndexed { index, component ->
            val type = Type.getType(component.descriptor)
            val defaultValue = convertLiteral(clazz, getDefaultValue(type))
            when (type.sort) {
                // Cast `null` to avoid ambiguity between constructors
                Type.OBJECT, Type.ARRAY -> makeCast(componentTypes[index], defaultValue)
                // The default is the int `0`, and invocation arguments are not narrowed
                Type.BYTE, Type.SHORT -> makeCast(makeType(type), defaultValue)
                else -> defaultValue
            }
        }

        return RecordInfo(
            components,
            recordComponents.map { it.name },
            canonicalConstructorDesc,
            canonicalParameterTypes = componentTypes,
            unannotatedComponentTypes,
            accessorSignatures,
            delegationArguments,
        )
    }

    private fun accessRank(access: Int): Int = when {
        access and Opcodes.ACC_PUBLIC != 0 -> 3
        access and Opcodes.ACC_PROTECTED != 0 -> 2
        access and Opcodes.ACC_PRIVATE != 0 -> 0
        else -> 1
    }

    private inline fun <T> sortClassMembers(
        members: List<T>,
        classPosition: KotlinPosition?,
        memberDataProvider: (T) -> MemberData,
    ): List<T> {
        val positionsMap = IdentityHashMap<T, MemberData>(members.size).also {
            members.associateWithTo(it, memberDataProvider)
        }
        return members.sortedWith(MembersPositionComparator(classPosition, positionsMap))
    }

    private fun classGenericSignature(
        clazz: ClassNode,
        typeAnnotations: List<TypeAnnotation<Annotation>>,
    ): ClassGenericSignature<Expression, TypeParameter> = if (clazz.signature != null) {
        signatureParser.parseClassSignature(clazz.signature, typeAnnotations)
    } else {
        fun rawSuperType(name: String, superTypeAnnotationIndex: Int): Expression = makeTypeFromAsmType(
            Type.getObjectType(name), typeAnnotations.forTarget(TypeReference.newSuperTypeReference(superTypeAnnotationIndex)),
            isVararg = false,
        )

        val rawSuperClass = rawSuperType(clazz.superName, SUPERCLASS_TYPE_ANNOTATION_INDEX)
        val rawInterfaces = clazz.interfaces.mapIndexedNotNull { index, name ->
            if (clazz.isAnnotation() && name == "java/lang/annotation/Annotation") return@mapIndexedNotNull null
            rawSuperType(name, index)
        }
        ClassGenericSignature(emptyList(), rawSuperClass, rawInterfaces)
    }

    protected class ClassSupertypes<Expr>(val superClass: Expr?, val interfaces: List<Expr>)
    private class SuperTypeCalculationFailure : RuntimeException()

    /** Whether [calculateSuperTypes] writes the supertypes of [clazz] from FIR instead of from its classfile. */
    internal fun correctsSuperTypes(clazz: ClassNode, declaration: IrDeclaration, packageFqName: String): Boolean {
        if (!correctErrorTypes) return false
        val typeAnnotations = collectTypeAnnotations(clazz.visibleTypeAnnotations, clazz.invisibleTypeAnnotations, clazz, packageFqName)
        val defaultSuperTypes = defaultSuperTypes(clazz, classGenericSignature(clazz, typeAnnotations), typeAnnotations)
        return superTypesToCorrect(clazz, declaration, defaultSuperTypes) != null
    }

    private fun defaultSuperTypes(
        clazz: ClassNode, genericType: ClassGenericSignature<Expression, TypeParameter>, typeAnnotations: List<TypeAnnotation<Annotation>>,
    ): ClassSupertypes<Expression> {
        val hasAnnotatedSuperClass =
            typeAnnotations.forTarget(TypeReference.newSuperTypeReference(SUPERCLASS_TYPE_ANNOTATION_INDEX)).isNotEmpty()
        val shouldEmitSuperClass = (clazz.superName != "java/lang/Object" || hasAnnotatedSuperClass) && !clazz.isEnum()

        return ClassSupertypes(
            if (shouldEmitSuperClass) genericType.superClass else null,
            genericType.interfaces
        )
    }

    // The written supertypes, if they differ from the classfile's in number or have error types
    private fun superTypesToCorrect(
        clazz: ClassNode, declaration: IrDeclaration, defaultSuperTypes: ClassSupertypes<Expression>,
    ): Pair<FirTypeRef?, List<FirTypeRef>>? {
        if (!correctErrorTypes) {
            return null
        }

        val firClass = ((declaration as? IrClass)?.metadata as? FirMetadataSource.Class)?.fir ?: return null
        val classSymbol = (firClass as? FirRegularClass)?.symbol ?: return null
        if (classSymbol.isLocal) return null
        if (JvmClassName.internalNameByClassId(classSymbol.classId) != clazz.name) return null

        val [superClass, superInterfaces] = partitionSuperTypes(firClass) ?: return null

        val session = kaptContext.firSession ?: return null

        val hasErrorTypes = (listOfNotNull(superClass) + superInterfaces).any { typeRef ->
            typeRef.coneType.forEachExpandedType(session) {
                if (it is ConeErrorType) return@any true
            }
            false
        }

        if ((superClass == null) == (defaultSuperTypes.superClass == null) &&
            superInterfaces.size == defaultSuperTypes.interfaces.size &&
            !hasErrorTypes
        ) {
            return null
        }

        return superClass to superInterfaces
    }

    private fun calculateSuperTypes(
        clazz: ClassNode, genericType: ClassGenericSignature<Expression, TypeParameter>, declaration: IrDeclaration,
        typeAnnotations: List<TypeAnnotation<Annotation>>,
    ): ClassSupertypes<Expression> {
        val defaultSuperTypes = defaultSuperTypes(clazz, genericType, typeAnnotations)
        val [superClass, superInterfaces] = superTypesToCorrect(clazz, declaration, defaultSuperTypes) ?: return defaultSuperTypes

        val firFile = findFirFile(declaration)

        fun nonErrorType(ref: FirTypeRef): Expression {
            assert(correctErrorTypes)

            // Error correction can change the number/order of supertypes. Match resolved types by JVM name,
            // not their position in the source, to retain annotations on the original ASM targets.
            val asmType = ref.coneTypeOrNull?.takeUnless { it is ConeErrorType }?.let {
                firJvmTypeMapper?.mapType(it, TypeMappingMode.SUPER_TYPE)
            }
            val superTypeAnnotationIndex = when (asmType?.internalName) {
                null -> null
                clazz.superName -> SUPERCLASS_TYPE_ANNOTATION_INDEX
                else -> clazz.interfaces.indexOf(asmType.internalName).takeIf { it >= 0 }
            }
            val annotations = superTypeAnnotationIndex?.let { typeAnnotations.forTarget(TypeReference.newSuperTypeReference(it)) }.orEmpty()
            return getNonErrorType<Expression>(true, firFile, { ref }, annotations, TypeMappingMode.SUPER_TYPE, false) {
                throw SuperTypeCalculationFailure()
            }
        }

        return try {
            ClassSupertypes(
                superClass?.let { nonErrorType(it) },
                superInterfaces.map { nonErrorType(it) }
            )
        } catch (_: SuperTypeCalculationFailure) {
            defaultSuperTypes
        }
    }

    private fun partitionSuperTypes(firClass: FirClass): Pair<FirTypeRef?, List<FirTypeRef>>? {
        val writtenSuperTypeRefs = firClass.superTypeRefs
            .filter { it.source?.kind == KtRealSourceElementKind }
            .takeIf { it.isNotEmpty() }
            ?: return Pair(null, emptyList())

        val callEntryRanges = with(firClass.moduleData.session.syntaxComponent) { firClass.source?.superTypeCallEntryRanges() }.orEmpty()

        fun FirTypeRef.isSuperTypeCallEntry(): Boolean {
            val source = this.source ?: return false
            return callEntryRanges.any { source.startOffset >= it.first && source.endOffset <= it.last }
        }

        val classEntries = mutableListOf<FirTypeRef>()
        val interfaceEntries = mutableListOf<FirTypeRef>()
        val otherEntries = mutableListOf<FirTypeRef>()

        for (entry in writtenSuperTypeRefs) {
            val isInterface = isSuperTypeDefinitelyInterface(entry)
            val container = when {
                isInterface != null -> if (isInterface) interfaceEntries else classEntries
                entry.isSuperTypeCallEntry() -> classEntries
                else -> otherEntries
            }
            container += entry
        }

        for (entry in otherEntries) {
            if (classEntries.isEmpty()) {
                if (firClass.hasOnlySecondaryConstructors()) {
                    classEntries += entry
                    continue
                }
            }

            interfaceEntries += entry
        }

        if (classEntries.size > 1) {
            // Error in user code, several entries were resolved to classes
            return null
        }

        return Pair(classEntries.firstOrNull(), interfaceEntries)
    }

    private fun isSuperTypeDefinitelyInterface(entry: FirTypeRef): Boolean? {
        val session = kaptContext.firSession ?: return null
        val coneType = entry.coneTypeOrNull ?: return null
        if (coneType is ConeErrorType) return null
        val superFirClass = coneType.toClassSymbol(session) ?: return null
        return superFirClass.classKind == ClassKind.INTERFACE
    }

    @OptIn(DirectDeclarationsAccess::class)
    private fun FirClass.hasOnlySecondaryConstructors(): Boolean {
        if (this !is FirRegularClass || classKind == ClassKind.INTERFACE || classKind == ClassKind.OBJECT) return false
        val constructors = declarations.filterIsInstance<FirConstructor>()
        return constructors.isNotEmpty() && constructors.none { it.isPrimary }
    }

    private tailrec fun checkIfValidTypeName(containingClass: ClassNode, type: Type): Boolean {
        if (type.sort == Type.ARRAY) {
            return checkIfValidTypeName(containingClass, type.elementType)
        }

        if (type.sort != Type.OBJECT) return true

        val internalName = type.internalName
        // Ignore type names with Java keywords in it
        if (internalName.split('/', '.').any { it in JAVA_KEYWORDS }) {
            if (strictMode) {
                kaptContext.reportKaptError(
                    "Can't generate a stub for '${containingClass.className}'.",
                    "Type name '${type.className}' contains a Java keyword."
                )
            }

            return false
        }

        val clazz = compiledClassByName[internalName] ?: return true

        if (doesInnerClassNameConflictWithOuter(clazz)) {
            if (strictMode) {
                kaptContext.reportKaptError(
                    "Can't generate a stub for '${containingClass.className}'.",
                    "Its name '${clazz.simpleName}' is the same as one of the outer class names.",
                    "Java forbids it. Please change one of the class names."
                )
            }

            return false
        }

        reportIfIllegalTypeUsage(containingClass, type)

        return true
    }

    private fun findContainingClassNode(clazz: ClassNode): ClassNode? {
        val innerClassForOuter = clazz.innerClasses.firstOrNull { it.name == clazz.name } ?: return null
        return compiledClassByName[innerClassForOuter.outerName]
    }

    // Java forbids outer and inner class names to be the same. Check if the names are different
    private tailrec fun doesInnerClassNameConflictWithOuter(
        clazz: ClassNode,
        outerClass: ClassNode? = findContainingClassNode(clazz),
    ): Boolean {
        if (outerClass == null) return false
        if (treeMaker.getSimpleName(clazz) == treeMaker.getSimpleName(outerClass)) return true
        // Try to find the containing class for outerClassNode (to check the whole tree recursively)
        val containingClassForOuterClass = findContainingClassNode(outerClass) ?: return false
        return doesInnerClassNameConflictWithOuter(clazz, containingClassForOuterClass)
    }

    // A Valhalla value class (JEP 401) is a class without ACC_IDENTITY, if the class files of the module can have value classes, which
    // [valueClassFlag] accounts for. The class file is checked instead of the declaration, as a Kotlin value class can be compiled as an
    // identity class, e.g., without Valhalla value classes or because of its superclass.
    private fun getValueClassFlag(clazz: ClassNode): Long =
        if (clazz.access and (Opcodes.ACC_INTERFACE or ACC_IDENTITY) == 0) valueClassFlag else 0L

    private fun getClassAccessFlags(clazz: ClassNode, irClass: IrClass): Int {
        var access = clazz.access
        if (irClass.isEnumClass) {
            // Enums are final in the bytecode, but "final enum" is not allowed in Java.
            access = access and Opcodes.ACC_FINAL.inv()
        }
        if ((irClass.parent as? IrClass)?.kind == ClassKind.INTERFACE) {
            // Classes inside interfaces should always be public and static.
            // See com.sun.tools.javac.comp.Enter.visitClassDef for more information.
            return (access or Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC) and
                    Opcodes.ACC_PRIVATE.inv() and Opcodes.ACC_PROTECTED.inv() // Remove private and protected modifiers
        }
        if (irClass.parent is IrClass && !irClass.isInner) {
            access = access or Opcodes.ACC_STATIC
        }
        return access
    }

    private fun convertField(
        field: FieldNode,
        containingClass: ClassNode,
        lineMappings: KaptLineMappingCollector,
        packageFqName: String,
        explicitInitializer: Expression? = null,
        asRecordComponent: Boolean = false,
    ): VariableDecl? {
        if (isSynthetic(field.access) || isIgnored(field.invisibleAnnotations)) return null
        val declaration = kaptContext.origins[field]?.declaration

        val modifiers = convertModifiers(
            containingClass,
            // Record components take no modifiers, only annotations
            if (asRecordComponent) field.access.toLong() and FIELD_MODIFIERS.inv() else field.access.toLong(),
            ElementKind.FIELD, packageFqName,
            field.visibleAnnotations, field.invisibleAnnotations,
            declaration?.annotations.orEmpty()
        )

        val isEnumField = isEnum(field.access)
        val name = field.name
        if (!isValidIdentifier(name)) return null

        val asmType = Type.getType(field.desc)

        val typeAnnotations = collectFieldTypeAnnotations(field, containingClass, packageFqName)

        if (!checkIfValidTypeName(containingClass, asmType)) {
            return null
        }

        // Enum type must be an identifier (Javac requirement)
        val convertedType = if (isEnumField) {
            val name = treeMaker.getQualifiedName(asmType).substringAfterLast('.')
            makeSimpleName(name)
        } else {
            convertFieldType(field, containingClass, typeAnnotations)
        }

        lineMappings.registerField(containingClass, field)

        if (asRecordComponent) return makeRecordComponent(field, modifiers, convertedType)

        val initializer = explicitInitializer ?: convertPropertyInitializer(containingClass, field)

        return makeField(field, modifiers, initializer, convertedType)
    }

    private fun convertFieldType(
        field: FieldNode,
        containingClass: ClassNode,
        typeAnnotations: List<Pair<TypePath?, Annotation>>,
    ): Expression {
        val irField = kaptContext.origins[field]?.declaration as? IrField

        val firField =
            when (val metadata = kaptContext.origins[field]?.let { kaptContext.firMetadataOf(it.declaration) }) {
                is FirMetadataSource.Property -> metadata.fir
                is FirMetadataSource.Field -> metadata.fir
                else -> null
            }
        val fieldTypeReference = firField?.returnTypeRef
        val isVarargProperty =
            (firField as? FirProperty)?.correspondingValueParameterFromPrimaryConstructor?.isVararg == true

        fun fieldTypeMappingModeByType(irField: IrField, type: KotlinTypeMarker): TypeMappingMode {
            val typeSystem: TypeSystemCommonBackendContext = when (type) {
                is IrType -> irTypeSystem
                is ConeKotlinType -> kaptContext.firSession!!.typeContext
                else -> error("Unexpected type: $type")
            }
            return if (irField.correspondingPropertySymbol?.owner?.isVar == true) {
                MethodSignatureMapper.getTypeMappingModeForParameter(typeSystem, irField, type)
            } else {
                MethodSignatureMapper.getTypeMappingModeForReturnType(typeSystem, irField, type)
            }
        }

        val fieldTypeMappingMode = irField?.let {
            // IR error types lose their generic arguments, so type mapping need to be reconstructed from FIR too
            if (it.type is IrErrorType && fieldTypeReference?.coneTypeOrNull != null)
                fieldTypeMappingModeByType(it, fieldTypeReference.coneType)
            else
                fieldTypeMappingModeByType(it, it.type)
        } ?: TypeMappingMode.DEFAULT

        return getNonErrorType(
            irField?.type?.containsErrorTypes() == true,
            getFileForClass(containingClass),
            // A vararg property's written type describes the element; make its implicit array explicit before correction.
            typeRefProvider = {
                fieldTypeReference?.let { if (isVarargProperty) it.asVarargArrayTypeRef() else it }
            },
            typeAnnotations = typeAnnotations,
            typeMappingMode = fieldTypeMappingMode,
            isVararg = false,
            ifNonError = {
                projectLegacyFunctionTypeKindsIfNeeded(fieldTypeReference, fieldTypeMappingMode, typeAnnotations, false)
                    ?: parseTypeSignatureOrUseAsmType(field.signature, Type.getType(field.desc), typeAnnotations, false)
            },
        )
    }

    private fun collectFieldTypeAnnotations(
        field: FieldNode,
        containingClass: ClassNode,
        packageFqName: String,
    ): List<Pair<TypePath?, Annotation>> {
        val annotations =
            collectTypeAnnotations(field.visibleTypeAnnotations, field.invisibleTypeAnnotations, containingClass, packageFqName)
        return annotations.forTarget(TypeReference.newTypeReference(TypeReference.FIELD))
    }

    private fun collectTypeAnnotations(
        visibleAnnotations: List<TypeAnnotationNode>?,
        invisibleAnnotations: List<TypeAnnotationNode>?,
        containingClass: ClassNode,
        packageFqName: String,
    ): List<TypeAnnotation<Annotation>> {
        return (visibleAnnotations.orEmpty() + invisibleAnnotations.orEmpty()).mapNotNull { typeAnnotation ->
            // Note that missing class-literal arguments of type annotations are not yet recovered using IR/FIR
            // Such a recovery is complicated and deferred until a real-world use case requires it.
            filterAndConvertAnnotation(containingClass, typeAnnotation, packageFqName)?.let { annotation ->
                TypeAnnotation(TypeReference(typeAnnotation.typeRef), typeAnnotation.typePath, annotation)
            }
        }
    }

    private fun convertPropertyInitializer(containingClass: ClassNode, field: FieldNode): Expression? {
        val value = field.value

        val irField = kaptContext.origins[field]?.declaration as? IrField
        val firInitializer = when (val metadata = irField?.metadata) {
            is FirMetadataSource.Field -> metadata.fir.initializer
            is FirMetadataSource.Property -> metadata.fir.initializer
            else -> null
        }
        if (value != null && firInitializer != null)
            return convertConstantValueArgumentsFir(containingClass, value, listOf(firInitializer))

        // Work-around for enum classes in companions.
        // In expressions "Foo.Companion.EnumClass", Java prefers static field over a type name, making the reference invalid.
        if (irField?.type?.classOrNull?.owner?.let { it.isEnumClass && it.isInsideCompanionObject() } == true) {
            return null
        }

        val firProperty = (irField?.metadata as? FirMetadataSource.Property)?.fir
        if (firProperty != null) {
            convertNonConstPropertyInitializerFir(firProperty, containingClass)?.let { return it }
        }

        if (isFinal(field.access)) {
            val type = Type.getType(field.desc)
            return convertLiteral(containingClass, getDefaultValue(type))
        }

        return null
    }

    @OptIn(SymbolInternals::class)
    private fun convertNonConstPropertyInitializerFir(property: FirProperty, containingClass: ClassNode): Expression? {
        val propertyInitializer = property.initializer ?: return null
        val reference = propertyInitializer.toReference(kaptContext.firSession!!)
        val expression =
            if (kaptContext.options[KaptFlag.DUMP_DEFAULT_PARAMETER_VALUES])
                ((reference as? FirPropertyFromParameterResolvedNamedReference)?.resolvedSymbol?.fir as? FirValueParameter)
                    ?.defaultValue ?: propertyInitializer
            else propertyInitializer
        val asmValue = evaluateFirExpression(expression) ?: return null
        return convertConstantValueArgumentsFir(containingClass, asmValue, listOf(expression))
    }

    private fun evaluateFirExpression(initialExpression: FirExpression): Any? {
        val session = kaptContext.firSession!!
        val expression =
            if (initialExpression is FirFunctionCall && withSession(session) { useArrayLiteralResolution() }) {
                @OptIn(ArrayLiteralResolution::class)
                FirArrayOfCallTransformer().transformFunctionCall(initialExpression, session)
            } else initialExpression

        val result = try {
            expression.evaluateAs<FirElement>(session)
        } catch (_: Exception) {
            null
        } ?: return null

        return when (result) {
            is FirLiteralExpression -> result.value?.let { constValue ->
                when (result.kind) {
                    ConstantValueKind.Int -> convertTo<Int>(constValue)
                    ConstantValueKind.UnsignedInt -> convertTo<Int>(constValue)
                    ConstantValueKind.Byte -> convertTo<Byte>(constValue)
                    ConstantValueKind.UnsignedByte -> convertTo<Byte>(constValue)
                    ConstantValueKind.Short -> convertTo<Short>(constValue)
                    ConstantValueKind.UnsignedShort -> convertTo<Short>(constValue)
                    else -> constValue
                }
            }
            is FirPropertyAccessExpression -> result.calleeReference.toResolvedEnumEntrySymbol()?.let { enumEntry ->
                val enumType = AsmUtil.asmTypeByClassId(enumEntry.callableId.classId!!)
                arrayOf(enumType.descriptor, enumEntry.name.asString())
            }
            is FirCollectionLiteral -> {
                result.argumentList.arguments.map(::evaluateFirExpression)
            }
            else -> null
        }
    }

    @Suppress("RedundantIf")
    private fun IrElement.isInsideCompanionObject(): Boolean {
        val parent = (this as? IrDeclaration)?.parent ?: return false
        if (parent is IrClass && parent.isCompanion) return true
        return parent.isInsideCompanionObject()
    }

    // @JvmExposeBoxed generates an exposed function, which is not an override.
    private fun IrSimpleFunction.isJvmOverride(): Boolean = when {
        overriddenSymbols.isEmpty() -> false
        !hasAnnotation(JvmStandardClassIds.JVM_EXPOSE_BOXED_ANNOTATION_FQ_NAME) -> true
        else -> overriddenSymbols.any { it.owner.name == name }
    }

    private fun convertMethod(
        method: MethodNode,
        containingClass: ClassNode,
        lineMappings: KaptLineMappingCollector,
        packageFqName: String,
        irClass: IrClass,
        recordInfo: RecordInfo?,
    ): MethodDecl? {
        // The scope of a method binds the simple names of its type parameters
        return treeMaker.withTypeScope(ownSimpleName = null, parseTypeParameterNames(method.signature)) {
            convertMethodInScope(method, containingClass, lineMappings, packageFqName, irClass, recordInfo)
        }
    }

    private fun convertMethodInScope(
        method: MethodNode,
        containingClass: ClassNode,
        lineMappings: KaptLineMappingCollector,
        packageFqName: String,
        irClass: IrClass,
        recordInfo: RecordInfo?,
    ): MethodDecl? {
        if (containingClass.isAnnotation() && isStatic(method.access)) return null
        if (isIgnored(method.invisibleAnnotations)) return null
        val declaration = kaptContext.origins[method]?.declaration as? IrFunction ?: return null

        val isAnnotationHolderForProperty =
            isSynthetic(method.access) && isStatic(method.access) && method.name.endsWith(JvmAbi.ANNOTATED_PROPERTY_METHOD_NAME_SUFFIX)

        if (isSynthetic(method.access) && !isAnnotationHolderForProperty) return null

        val isOverridden = declaration is IrSimpleFunction && declaration.isJvmOverride()
        val visibleAnnotations = if (isOverridden) {
            (method.visibleAnnotations ?: emptyList()) + AnnotationNode(Type.getType(Override::class.java).descriptor)
        } else {
            method.visibleAnnotations
        }

        val isConstructor = method.name == "<init>"
        val isRecordCanonicalConstructor = recordInfo != null && isConstructor && method.desc == recordInfo.canonicalConstructorDesc

        val name = method.name
        if (!isValidIdentifier(name, canBeConstructor = isConstructor)) return null

        val modifiers = convertModifiers(
            containingClass,
            if (containingClass.isEnum() && isConstructor)
                (method.access.toLong() and VISIBILITY_MODIFIERS.inv())
            else
                method.access.toLong(),
            ElementKind.METHOD, packageFqName, visibleAnnotations, method.invisibleAnnotations, declaration.annotations
        )

        val asmReturnType = Type.getReturnType(method.desc)
        val typeAnnotations = collectTypeAnnotations(
            method.visibleTypeAnnotations, method.invisibleTypeAnnotations, containingClass, packageFqName,
        )
        val returnType = if (isConstructor) null else makeTypeFromAsmType(
            asmReturnType,
            typeAnnotations.forTarget(TypeReference.newTypeReference(TypeReference.METHOD_RETURN)),
            isVararg = false,
        )

        val parametersInfo = method.getParametersInfo(containingClass, irClass.isInner, declaration)

        if (!checkIfValidTypeName(containingClass, asmReturnType)
            || parametersInfo.any { !checkIfValidTypeName(containingClass, it.type) }
        ) {
            return null
        }

        val varargParameterIndex = parametersInfo.lastIndex.takeIf {
            it >= 0 && method.isVarargs() && parametersInfo[it].type.sort == Type.ARRAY
        }

        // The backend excludes synthetic constructor parameters from type-annotation indices, just as getParametersInfo does.
        val parameterTypes = parametersInfo.mapIndexed { index, info ->
            makeTypeFromAsmType(
                info.type,
                typeAnnotations.forTarget(TypeReference.newFormalParameterReference(index)),
                isVararg = index == varargParameterIndex,
            )
        }

        val isRecordCanonicalMember = isRecordCanonicalConstructor ||
                recordInfo != null && !isStatic(method.access) && method.name + method.desc in recordInfo.accessorSignatures

        // No exceptions are emitted for record's canonical constructor or accessors, Java forbids them.
        // Kotlin @Throws arguments are class literals, so cannot be generic and do not need refinement from the generic signature.
        val exceptionTypes = if (isRecordCanonicalMember) emptyList() else method.exceptions.mapIndexed { index, name ->
            makeTypeFromAsmType(
                Type.getObjectType(name), typeAnnotations.forTarget(TypeReference.newExceptionReference(index)), isVararg = false
            )
        }

        val genericSignature = extractMethodSignatureTypes(
            declaration, exceptionTypes, returnType, method, parameterTypes, typeAnnotations, varargParameterIndex,
        )
        // Java requires the canonical constructor parameters to have exactly the component types, but Kotlin maps declaration-site
        // variance differently for them. Per https://kotlinlang.org/docs/java-to-kotlin-interop.html#variant-generics, wildcards are
        // generated for parameters but not for return values, and a component is typed like its field and accessor, i.e. a return value.
        // E.g. a `Map<String, List<Number>>` component is `Map<String, ? extends List<? extends Number>>` in the bytecode constructor.
        // Final type arguments (`List<String>`) get no wildcard, and `@JvmWildcard`/`@JvmSuppressWildcards` can make the two agree.
        val stubParameterTypes = if (isRecordCanonicalConstructor) recordInfo.canonicalParameterTypes else genericSignature.parameterTypes

        val parameterNames = parametersInfo.mapIndexed { index, info ->
            when {
                info.name == "_" -> "p$index"
                isValidIdentifier(info.name) -> info.name
                else -> "p" + index + "_" + info.name.hashCode().ushr(1)
            }
        }

        val parameters: List<VariableDecl> = parametersInfo.mapIndexed { index, info ->
            val varargs = if (index == varargParameterIndex) Flags.VARARGS else 0L
            val modifiers = convertModifiers(
                containingClass,
                info.flags or varargs or Flags.PARAMETER,
                ElementKind.PARAMETER,
                packageFqName,
                info.visibleAnnotations,
                info.invisibleAnnotations,
                info.irAnnotations,
            )

            val type = stubParameterTypes[index]

            makeParameter(parameterNames[index], type, modifiers)
        }

        val defaultValue = method.annotationDefault?.let { convertLiteral(containingClass, it) }

        val body: Block? = if (defaultValue != null) {
            null
        } else if (isAbstract(method.access)) {
            null
        } else if (isConstructor && containingClass.isEnum()) {
            makeBlock(emptyList())
        } else if (isRecordCanonicalConstructor) {
            makeBlock(recordInfo.componentNames.zip(parameterNames, ::makeFieldAssignmentStatement))
        } else if (isConstructor && recordInfo != null) {
            makeBlock(listOf(makeSimpleCallStatement("this", recordInfo.delegationArguments)))
        } else if (isConstructor) {
            val superClass = declaration.parentAsClass.getNonErrorSuperClassNotAny()
            val superClassConstructor =
                superClass.constructors.find {
                    (it.visibility == DescriptorVisibilities.PUBLIC || it.visibility == DescriptorVisibilities.PROTECTED) &&
                            it.origin != JvmLoweredDeclarationOrigin.SYNTHETIC_ACCESSOR_FOR_HIDDEN_CONSTRUCTOR
                }

            val superClassConstructorCall: List<Statement> = if (superClassConstructor != null) {
                val args = superClassConstructor.parameters.map { param ->
                    val defaultValue = IrConstImpl.defaultValueForType(UNDEFINED_OFFSET, UNDEFINED_OFFSET, param.type)
                    convertLiteral(containingClass, defaultValue.value)
                }
                listOf(makeSimpleCallStatement("super", args))
            } else {
                emptyList()
            }

            makeBlock(superClassConstructorCall)
        } else if (asmReturnType == Type.VOID_TYPE) {
            makeBlock(emptyList())
        } else {
            // Unlike `return null`, `throw null` compiles for any return type, including null-restricted ones.
            makeBlock(listOf(makeThrow(makeNullLiteral())))
        }

        lineMappings.registerMethod(containingClass, method)

        // Match getJavacSignature: a registered signature must omit type annotations and represent varargs as arrays.
        // Reuse the normal correction/mapping pipeline, since erased ASM types alone lose generic and unresolved type names.
        val signatureParameterTypes = if (isRecordCanonicalConstructor) recordInfo.unannotatedComponentTypes else {
            extractMethodSignatureTypes(
                declaration, exceptionTypes, returnType, method, parametersInfo.map { makeType(it.type) }, emptyList(), null,
            ).parameterTypes
        }
        val signature = buildString {
            append(name)
            signatureParameterTypes.joinTo(this, prefix = "(", postfix = ")")
        }
        lineMappings.registerSignature(signature, method)

        return makeMethod(method, irClass, modifiers, genericSignature, parameters, exceptionTypes, body, defaultValue)
    }

    private fun IrClass.getNonErrorSuperClassNotAny(): IrClass {
        // FIR keeps error supertypes
        for (supertype in superTypes) {
            if (supertype !is IrErrorType && !supertype.isAny()) {
                val superclass = supertype.classOrNull?.owner ?: continue
                if (superclass.isClass || superclass.isEnumClass) return superclass
            }
        }
        return kaptContext.irBuiltIns.anyClass.owner
    }

    private fun isIgnored(annotations: List<AnnotationNode>?): Boolean {
        val kaptIgnoredAnnotationFqName = KaptIgnored::class.java.name
        return annotations?.any { Type.getType(it.desc).className == kaptIgnoredAnnotationFqName } ?: false
    }

    @OptIn(SymbolInternals::class)
    private fun extractMethodSignatureTypes(
        declaration: IrFunction,
        rawExceptionTypes: List<Expression>,
        returnType: Expression?,
        method: MethodNode,
        parameterTypes: List<Expression>,
        typeAnnotations: List<TypeAnnotation<Annotation>>,
        varargParameterIndex: Int?,
    ): SignatureParser.MethodGenericSignature<Expression, TypeParameter> {
        val irValueParameters = declaration.parameters.filter { it.kind == IrParameterKind.Regular }
        val contextParameters = declaration.parameters.filter { it.kind == IrParameterKind.Context }
        val extensionReceiver = declaration.parameters.find { it.kind == IrParameterKind.ExtensionReceiver }
        val regularParametersOffset = contextParameters.size + (if (extensionReceiver == null) 0 else 1)
        val firCallable =
            when (val metadata = kaptContext.origins[method]?.let { kaptContext.firMetadataOf(it.declaration) }) {
                is FirMetadataSource.Function -> metadata.fir
                is FirMetadataSource.Property -> metadata.fir
                is FirMetadataSource.Field -> metadata.fir
                else -> null
            }

        val firProperty =
            when (firCallable) {
                is FirPropertyAccessor -> firCallable.propertySymbol.fir
                is FirProperty -> firCallable
                else -> null
            }

        val firFile = findFirFile(declaration)

        val returnTypeReference = when (firCallable) {
            is FirPropertyAccessor if declaration.isGetter -> firCallable.returnTypeRef
            is FirProperty if declaration.isGetter -> firCallable.returnTypeRef
            is FirFunction -> firCallable.returnTypeRef
            else -> null
        }

        fun typeMappingMode(type: IrType, typeRef: FirTypeRef?, isReturnType: Boolean): TypeMappingMode {
            // when the entire IR type is an error type, we should use the FIR type reference if present
            val typeToMap = if (type is IrErrorType) typeRef?.coneTypeOrNull ?: type else type
            val typeSystem = if (typeToMap is ConeKotlinType) kaptContext.firSession!!.typeContext else irTypeSystem
            return if (isReturnType) {
                MethodSignatureMapper.getTypeMappingModeForReturnType(typeSystem, declaration, typeToMap)
            } else {
                MethodSignatureMapper.getTypeMappingModeForParameter(typeSystem, declaration, typeToMap)
            }
        }

        val returnTypeMappingMode = typeMappingMode(declaration.returnType, returnTypeReference, isReturnType = true)

        fun nonErrorParameterTypeProvider(index: Int, lazyType: () -> Expression): Expression {
            val parameterAnnotations = typeAnnotations.forTarget(TypeReference.newFormalParameterReference(index))
            val isVararg = index == varargParameterIndex

            fun getNonErrorMethodParameterType(
                type: IrType,
                typeReference: FirTypeRef?,
                isSourceVararg: Boolean,
            ): Expression {
                val typeMappingMode = typeMappingMode(type, typeReference, false)
                return getNonErrorType(
                    type.containsErrorTypes(),
                    firFile,
                    typeRefProvider = {
                        typeReference?.let { if (isSourceVararg) it.asVarargArrayTypeRef() else it }
                    },
                    typeAnnotations = parameterAnnotations,
                    typeMappingMode = typeMappingMode,
                    isVararg = isVararg,
                    ifNonError = {
                        typeReference?.let { projectLegacyFunctionTypeKindsIfNeeded(it, typeMappingMode, parameterAnnotations, isVararg) }
                            ?: lazyType()
                    }
                )
            }

            val firParameterSource = if (declaration.isGetter || declaration.isSetter) firProperty else firCallable
            if (index < contextParameters.size) {
                return getNonErrorMethodParameterType(
                    contextParameters[index].type, firParameterSource?.contextParameters?.getOrNull(index)?.returnTypeRef,
                    false,
                )
            }
            if (index == contextParameters.size && extensionReceiver != null) {
                return getNonErrorMethodParameterType(extensionReceiver.type, firParameterSource?.receiverParameter?.typeRef, false)
            }

            if (irValueParameters.size + regularParametersOffset != parameterTypes.size || index >= parameterTypes.size) {
                return lazyType()
            }

            val valueParameterIndex = index - regularParametersOffset
            val irParameter = irValueParameters[valueParameterIndex]

            if (declaration.isSetter) {
                return getNonErrorMethodParameterType(irParameter.type, firProperty?.returnTypeRef, false)
            }

            val sourceFunction = firCallable as? FirFunction
            val sourceReturnType = sourceFunction?.returnTypeRef
            return if (isContinuationParameter(irParameter)) {
                makeCorrectedContinuationParameterType(declaration, irParameter, sourceReturnType, firFile, parameterAnnotations)
                    ?: lazyType()
            } else getNonErrorMethodParameterType(
                irParameter.type,
                sourceFunction?.valueParameters?.getOrNull(valueParameterIndex)?.returnTypeRef,
                isSourceVararg = irParameter.varargElementType != null,
            )
        }

        val genericSignature = if (method.signature == null) {
            val nonErrorParameterTypes = parameterTypes.mapIndexed { index, parameterType ->
                nonErrorParameterTypeProvider(index) { parameterType }
            }
            SignatureParser.MethodGenericSignature(emptyList(), nonErrorParameterTypes, rawExceptionTypes, returnType)
        } else {
            signatureParser.parseMethodSignature(
                method.signature, parameterTypes, hasReturnType = returnType != null,
                typeAnnotations, varargParameterIndex,
                ::nonErrorParameterTypeProvider
            )
        }

        val returnTypeAnnotations = typeAnnotations.forTarget(TypeReference.newTypeReference(TypeReference.METHOD_RETURN))
        val isVarargPropertyGetter = declaration.isGetter &&
                firProperty?.correspondingValueParameterFromPrimaryConstructor?.isVararg == true
        // A vararg property's getter returns the implicit array, while its written type describes the element.
        val refinedReturnType = getNonErrorType(
            declaration.returnType.containsErrorTypes(),
            firFile,
            typeRefProvider = {
                returnTypeReference?.let { if (isVarargPropertyGetter) it.asVarargArrayTypeRef() else it }
            },
            typeAnnotations = returnTypeAnnotations,
            typeMappingMode = returnTypeMappingMode,
            isVararg = false,
            ifNonError = {
                projectLegacyFunctionTypeKindsIfNeeded(returnTypeReference, returnTypeMappingMode, returnTypeAnnotations, false)
                    ?: genericSignature.returnType
            }
        )

        return genericSignature.withRefinedReturnType(refinedReturnType)
    }

    // Rebuilds Continuation<R> parameter using FIR for return type R while preserving the JVM wildcard and type annotations.
    // Due to a difference between type mapping modes for return types and parameter types, variances of type components inside R
    // may also change.
    // Returns null when FIR lacks the return type or the Continuation argument cannot be reconstructed.
    private fun makeCorrectedContinuationParameterType(
        declaration: IrFunction,
        irParameter: IrValueParameter,
        sourceReturnType: FirTypeRef?,
        firFile: FirFile?,
        parameterAnnotations: List<Pair<TypePath?, Annotation>>,
    ): Expression? {
        if (sourceReturnType == null) return null
        val typeMappingMode = MethodSignatureMapper.getTypeMappingModeForParameter(irTypeSystem, declaration, irParameter.type)
        val cursor = TypeAnnotationCursor(parameterAnnotations)
        val argumentCursor = cursor.typeArgument(0)
        var argument: Expression? = null
        with(irTypeSystem) {
            processGenericArguments(
                irParameter.type.getArguments(),
                irParameter.type.typeConstructor().getParameters(),
                typeMappingMode,
                processUnboundedWildcard = {},
                processTypeArgument = { _, _, variance, _, argumentMode ->
                    val annotations = (if (variance == Variance.INVARIANT) {
                        argumentCursor
                    } else {
                        argumentCursor.wildcardBound()
                    }).asRelativeTypeAnnotations()
                    val correctedReturnType: Expression = getNonErrorType(
                        irParameter.type.containsErrorTypes(), firFile,
                        typeRefProvider = { sourceReturnType },
                        typeAnnotations = annotations,
                        typeMappingMode = argumentMode,
                        isVararg = false,
                        ifNonError = {
                            projectLegacyFunctionTypeKindsIfNeeded(sourceReturnType, argumentMode, annotations, false)
                        },
                    ) ?: return@processGenericArguments

                    argument = if (variance == Variance.INVARIANT) {
                        correctedReturnType
                    } else {
                        val wildcard = makeWildcard(if (variance == Variance.IN_VARIANCE) '-' else '+', correctedReturnType)
                        val wildcardAnnotations = argumentCursor.annotationsHere()
                        if (wildcardAnnotations.isEmpty()) wildcard
                        else makeAnnotatedType(wildcard, wildcardAnnotations)
                    }
                },
            )
        }
        return argument?.let {
            makeTypeApply(makeClassType(CONTINUATION_ASM_TYPE.internalName, cursor.annotationsHere()), listOf(it))
        }
    }

    private fun isContinuationParameter(parameter: IrValueParameter): Boolean =
        parameter.name.asString() == SUSPEND_FUNCTION_COMPLETION_PARAMETER_NAME &&
                parameter.origin == JvmLoweredDeclarationOrigin.CONTINUATION_CLASS

    private fun <T : Expression?> getNonErrorType(
        containsErrorTypes: Boolean,
        firFile: FirFile?,
        typeRefProvider: () -> FirTypeRef?,
        typeAnnotations: List<Pair<TypePath?, Annotation>>,
        typeMappingMode: TypeMappingMode,
        isVararg: Boolean,
        ifNonError: () -> T,
    ): T {
        if (!correctErrorTypes) {
            return ifNonError()
        }

        if (containsErrorTypes) {
            val typeRef = typeRefProvider()
            if (typeRef != null && firFile != null) {
                correctedTypeCount++
                @Suppress("UNCHECKED_CAST")
                return ErrorTypeCorrector(this, firFile).convert(typeRef, typeAnnotations, typeMappingMode, isVararg) as T
            }
        }

        return replaceNonExistentClass(ifNonError())
    }

    private fun <T : Expression?> replaceNonExistentClass(type: T): T {
        if (correctErrorTypes && type != null && isNonExistentClass(type)) {
            correctedTypeCount++
            @Suppress("UNCHECKED_CAST")
            return makeQualifiedName("java.lang.Object") as T
        }

        return type
    }

    /** Called with the type and the arguments (from [makeAssignExpression]) the stub gives [annotation]. */
    internal open fun annotationConverted(annotation: AnnotationNode, type: Expression, arguments: List<Expression>) {}

    /** Whether to leave out a field or method of a class: the stub has none for it. */
    internal open fun skipsMember(member: Any): Boolean = false

    private fun FirAnnotation.convertNonErrorAnnotationType(type: IrType, containingClass: ClassNode): Expression? =
        if (correctErrorTypes && type.containsErrorTypes())
            convertFirType(resolvedType, containingClass)
        else null

    private fun isValidQualifiedName(name: FqName) = name.pathSegments().all { isValidIdentifier(it.asString()) }

    private fun isValidIdentifier(name: String, canBeConstructor: Boolean = false): Boolean {
        if (canBeConstructor && name == "<init>") {
            return true
        }

        if (name in JAVA_KEYWORDS) return false

        if (name.isEmpty()
            || !Character.isJavaIdentifierStart(name[0])
            || name.drop(1).any { !Character.isJavaIdentifierPart(it) }
        ) {
            return false
        }

        return true
    }

    private fun convertModifiers(
        containingClass: ClassNode,
        access: Long,
        kind: ElementKind,
        packageFqName: String,
        visibleAnnotations: List<AnnotationNode>?,
        invisibleAnnotations: List<AnnotationNode>?,
        irAnnotations: List<IrAnnotation>,
    ): Modifiers {
        val convertedAnnotations = mutableListOf<Annotation>()
        var seenOverride = false
        val seenAnnotations = mutableSetOf<IrAnnotation>()
        fun convertAndAdd(annotation: AnnotationNode) {
            if (annotation.desc == "Ljava/lang/Override;") {
                if (seenOverride) return  // KT-34569: skip duplicate @Override annotations
                seenOverride = true
            }
            // Missing annotation classes can match against multiple annotation descriptors
            val irAnnotation = irAnnotations.firstOrNull {
                it !in seenAnnotations && checkIfAnnotationValueMatches(annotation, it.toConstantValue())
            }?.also {
                seenAnnotations += it
            }
            filterAndConvertAnnotation(containingClass, annotation, packageFqName, irAnnotation)?.let { convertedAnnotations.add(it) }
        }

        visibleAnnotations?.forEach { convertAndAdd(it) }
        invisibleAnnotations?.forEach { convertAndAdd(it) }

        if (isDeprecated(access)) {
            convertedAnnotations.add(makeAnnotation(makeType(Type.getType(Deprecated::class.java)), emptyList()))
        }

        val flags = when (kind) {
            ElementKind.ENUM -> access and CLASS_MODIFIERS and Opcodes.ACC_ABSTRACT.inv().toLong()
            ElementKind.CLASS -> access and (CLASS_MODIFIERS or valueClassFlag)
            ElementKind.METHOD if isDefaultInterfaceMethod(containingClass, access.toInt()) ->
                (access and METHOD_MODIFIERS) or Flags.DEFAULT
            ElementKind.METHOD -> access and METHOD_MODIFIERS
            ElementKind.FIELD -> access and FIELD_MODIFIERS
            ElementKind.PARAMETER -> access and PARAMETER_MODIFIERS
            else -> throw IllegalArgumentException("Invalid element kind: $kind")
        }

        val isEnumField = kind == ElementKind.FIELD && isEnum(access.toInt())
        return makeModifiers(kind, isEnumField, flags, convertedAnnotations)
    }

    private fun filterAndConvertAnnotation(
        containingClass: ClassNode,
        annotation: AnnotationNode,
        packageFqName: String? = "",
        irAnnotation: IrAnnotation? = null
    ): Annotation? {
        val annotationType = Type.getType(annotation.desc)
        val fqName = treeMaker.getQualifiedName(annotationType)
        val filterOut = BLACKLISTED_ANNOTATIONS.any { fqName.startsWith(it) } ||
                (stripMetadata && fqName == KOTLIN_METADATA_ANNOTATION)
        if (filterOut) {
            reportIfIllegalTypeUsage(containingClass, annotationType)
            return null
        }
        return convertAnnotation(containingClass, annotation, packageFqName, irAnnotation)
    }

    private fun convertAnnotation(
        containingClass: ClassNode,
        annotation: AnnotationNode,
        packageFqName: String? = "",
        irAnnotation: IrAnnotation? = null,
        // The FIR of this annotation if it is an argument of another annotation
        firCallFromOuter: FirFunctionCall? = null,
    ): Annotation {
        val annotationType = Type.getType(annotation.desc)
        val fqName = treeMaker.getQualifiedName(annotationType)
        reportIfIllegalTypeUsage(containingClass, annotationType)

        val nameFromNode = if ('.' in fqName && fqName.substringBeforeLast('.', "") == packageFqName) {
            // simple name is preferred
            fqName.substring(packageFqName.length + 1)
        } else {
            fqName
        }

        val firSource = irAnnotation?.source as? FirAnnotationSourceElement
        val firAnnotation = firSource?.fir
        val convertedAnnotationType: Expression =
            firAnnotation?.convertNonErrorAnnotationType(irAnnotation.type, containingClass)
                ?: replaceNonExistentClass(makeQualifiedName(nameFromNode))

        val firCall: FirCall? = (firAnnotation as? FirAnnotationCall) ?: firCallFromOuter
        val firOriginalArgMapping = firCall?.resolvedArgumentMapping?.map { it.value.name to it.key }?.toMap().orEmpty()
        val firArgMapping = firAnnotation?.argumentMapping?.mapping ?: firOriginalArgMapping

        val constantValues = pairedListToMap(annotation.values)

        val convertedArguments: List<Expression> = when {
            correctErrorTypes && firAnnotation is FirAnnotationCall && firAnnotation.resolvedType is ConeErrorType -> {
                convertArgumentsFromFir(containingClass, firAnnotation)
            }
            firArgMapping.isNotEmpty() -> {
                val allParameterNames = firArgMapping.keys.mapTo(mutableSetOf()) { it.asString() } + constantValues.keys
                allParameterNames.mapNotNull { strName ->
                    val name = Name.identifier(strName)
                    val firArg = firOriginalArgMapping[name] ?: firArgMapping[name]
                    convertAnnotationArgumentWithNameFir(containingClass, constantValues[strName], firArg, strName)
                }
            }
            else -> constantValues.mapNotNull { [parameterName, arg] ->
                convertAnnotationArgumentWithName(containingClass, arg, parameterName)
            }
        }

        annotationConverted(annotation, convertedAnnotationType, convertedArguments)
        return makeAnnotation(convertedAnnotationType, convertedArguments)
    }

    /**
     * Converts the arguments of an unresolved annotation, which the classfile lacks.
     * As in Java, an argument without a name is the `value` of the annotation.
     */
    private fun convertArgumentsFromFir(containingClass: ClassNode, call: FirCall): List<Expression> {
        val parameters = call.resolvedArgumentMapping.orEmpty()
        // Arguments of unresolved calls have their names only here
        val originalArguments = (call.argumentList as? FirResolvedArgumentList)?.originalArgumentList?.arguments.orEmpty()
        val argumentsByName = call.arguments.withIndex().groupBy(
            { [index, argument] ->
                val name = parameters[argument]?.name ?: (originalArguments.getOrNull(index) as? FirNamedArgumentExpression)?.name
                name?.asString() ?: "value"
            },
            { it.value },
        )
        // Java has no varargs in annotations, so an omitted one has to be an empty array
        val omittedVarargs = (call as? FirResolvable)?.calleeReference?.toResolvedConstructorSymbol()?.valueParameterSymbols.orEmpty()
            .filter { it.isVararg && !it.hasDefaultValue && it.name.asString() !in argumentsByName }
            .associate { it.name.asString() to emptyList<FirExpression>() }
        return (argumentsByName + omittedVarargs).mapNotNull { [name, arguments] ->
            if (!isValidIdentifier(name)) return@mapNotNull null
            val value = if (arguments.size == 1) convertValueFromFir(containingClass, arguments.single())
            else convertArrayFromFir(containingClass, arguments)
            value?.let { makeAssignExpression(name, it) }
        }
    }

    private fun convertArrayFromFir(containingClass: ClassNode, elements: List<FirExpression>): Expression? =
        makeArray(elements.flattenSpreads()?.map { convertValueFromFir(containingClass, it) ?: return null } ?: return null)

    private fun List<FirExpression>.flattenSpreads(): List<FirExpression>? = flatMap {
        if (it is FirSpreadArgumentExpression) it.arrayElements()?.flattenSpreads() ?: return null else listOf(it)
    }

    private fun FirExpression.arrayElements(): List<FirExpression>? = when (this) {
        is FirWrappedArgumentExpression -> expression.arrayElements()
        is FirVarargArgumentsExpression -> arguments
        is FirCollectionLiteral -> arguments
        // Without an expected type, `[...]` may be resolved to a call that creates a list
        is FirFunctionCall if (isArrayOfOrArrayDotOfCall() ||
                calleeReference.source?.kind == KtFakeSourceElementKind.CalleeReferenceForOperatorOfCall) -> unwrapArgumentsOfArrayOfCall()
        else -> null
    }

    private fun convertValueFromFir(containingClass: ClassNode, value: FirExpression): Expression? {
        value.arrayElements()?.let { return convertArrayFromFir(containingClass, it) }
        return when (value) {
            is FirGetClassCall -> convertFirGetClassCall(value, containingClass)
            is FirPropertyAccessExpression if (value.resolvedType is ConeErrorType) -> convertUnresolvedName(value, containingClass)
            // Nested annotation
            is FirFunctionCall if (value.resolvedType is ConeErrorType || value.calleeReference.toResolvedConstructorSymbol() != null) ->
                convertUnresolvedName(value, containingClass)
                    ?.let { makeAnnotation(it, convertArgumentsFromFir(containingClass, value)) }
            else -> evaluateFirExpression(value)?.let { convertConstantValueArgumentsFir(containingClass, it, listOf(value)) }
        }
    }

    private fun convertAnnotationArgumentWithNameFir(
        containingClass: ClassNode,
        constantValue: Any?,
        value: FirExpression?,
        name: String,
    ): Expression? {
        if (!isValidIdentifier(name)) return null
        val expr = when (value) {
            is FirCollectionLiteral -> {
                convertConstantValueArgumentsFir(containingClass, constantValue, value.arguments)
            }
            is FirVarargArgumentsExpression -> {
                convertConstantValueArgumentsFir(containingClass, constantValue, value.arguments.unwrapSpreadArguments())
            }
            is FirFunctionCall if (value.isArrayOfOrArrayDotOfCall()) -> {
                convertConstantValueArgumentsFir(containingClass, constantValue, value.unwrapArgumentsOfArrayOfCall())
            }
            is FirGetClassCall -> {
                convertFirGetClassCall(value, containingClass)
            }
            is FirPropertyAccessExpression if (value.resolvedType is ConeErrorType) -> {
                // Unresolved enum value
                convertUnresolvedName(value, containingClass)
            }
            else -> {
                convertConstantValueArgumentsFir(containingClass, constantValue, listOfNotNull(value))
            }
        } ?: return null

        return makeAssignExpression(name, expr)
    }

    private fun convertConstantValueArgumentsFir(
        containingClass: ClassNode,
        constantValue: Any?,
        args: List<FirExpression>
    ): Expression {
        if (constantValue is List<*>) {
            if (args.size > constantValue.size) {
                // the expected reason for "extra" args is class literals with error (missing) types

                if (args.size == 1 && args[0] is FirSpreadArgumentExpression) {
                    return convertFirSpreadArgumentExpression(args[0] as FirSpreadArgumentExpression, containingClass)
                }

                val convertedLiterals = args.mapNotNull { convertFirGetClassCall(it, containingClass) }
                if (convertedLiterals.size == args.size) {
                    return makeArray(convertedLiterals)
                }
            }
        }

        if (constantValue.isOfPrimitiveType() && args.size == 1) {
            // Do not inline primitive constants
            tryParseReferenceToIntConstant(args.single())?.let { return it }
        } else if (constantValue is List<*> &&
            constantValue.isNotEmpty() &&
            args.isNotEmpty() &&
            constantValue.all { it.isOfPrimitiveType() }
        ) {
            val parsed = args.mapNotNull(::tryParseReferenceToIntConstant)
            if (parsed.size == args.size) {
                return makeArray(parsed)
            }
        }

        // Nested annotations are converted with their FIR too, as the classfile lacks their arguments that refer to unresolved classes
        fun convertNested(node: Any?, call: FirExpression): Expression =
            convertAnnotation(containingClass, node as AnnotationNode, packageFqName = null, irAnnotation = null, call as FirFunctionCall)
        if (constantValue is AnnotationNode && args.singleOrNull() is FirFunctionCall) {
            return convertNested(constantValue, args.single())
        }
        if (constantValue is List<*> && constantValue.size == args.size &&
            constantValue.all { it is AnnotationNode } && args.all { it is FirFunctionCall }
        ) {
            return makeArray(constantValue.zip(args, ::convertNested))
        }

        return convertLiteral(containingClass, constantValue)
    }

    private fun tryParseReferenceToIntConstant(expression: FirExpression): Expression? {
        if (expression !is FirPropertyAccessExpression) return null
        val field = expression.calleeReference.resolved?.resolvedSymbol as? FirFieldSymbol ?: return null
        if (!field.isJavaOrEnhancement || field.dispatchReceiverType != null) return null
        val containingClass = field.containingClassLookupTag() ?: return null
        val fqName = containingClass.classId.asSingleFqName().child(field.name)
        return makeQualifiedName(fqName)
    }

    private fun convertFirSpreadArgumentExpression(
        argumentExpression: FirSpreadArgumentExpression,
        containingClass: ClassNode,
    ): Expression {
        val arguments = when (val expression = argumentExpression.expression) {
            is FirCollectionLiteral -> expression.arguments
            is FirFunctionCall if (expression.isArrayOfOrArrayDotOfCall()) -> expression.unwrapArgumentsOfArrayOfCall()
            else -> return makeArray([])
        }
        val converted = arguments.mapNotNull { convertFirGetClassCall(it, containingClass) }
        return makeArray(converted)
    }

    private fun List<FirExpression>.unwrapSpreadArguments(): List<FirExpression> = flatMap { argument ->
        if (argument !is FirSpreadArgumentExpression) return@flatMap listOf(argument)
        when (val expression = argument.expression) {
            is FirCollectionLiteral -> expression.arguments
            is FirFunctionCall if (expression.isArrayOfOrArrayDotOfCall()) -> expression.unwrapArgumentsOfArrayOfCall()
            else -> listOf(argument)
        }
    }

    private fun convertFirGetClassCall(expression: FirExpression, containingClass: ClassNode): Expression? {
        if (expression !is FirGetClassCall) return null
        val argument = expression.argument
        val convertedType = if (argument is FirPropertyAccessExpression && argument.resolvedType is ConeErrorType) {
            convertUnresolvedName(argument, containingClass)
        } else {
            expression.resolvedType.typeArguments.single().type?.let { convertFirType(it, containingClass) }
        } ?: return null
        return makeSelect(convertedType, "class")
    }

    /** Unlike the error type of [expression], the result has the resolved part of the qualifier: an existing package or class. */
    private fun convertUnresolvedName(expression: FirExpression, containingClass: ClassNode): Expression? {
        val type = expression.resolvedType
        val name = ((type as? ConeErrorType)?.diagnostic as? ConeUnresolvedNameError)?.qualifier
        val receiver = (expression as? FirQualifiedAccessExpression)?.explicitReceiver
        if (name == null || receiver == null) return convertFirType(type, containingClass)
        val convertedReceiver =
            if (receiver is FirResolvedQualifier) makeQualifiedName(receiver.classId?.asSingleFqName() ?: receiver.packageFqName)
            else convertUnresolvedName(receiver, containingClass) ?: return null
        return makeSelect(convertedReceiver, name)
    }

    private fun convertFirType(originalType: ConeKotlinType, containingClass: ClassNode): Expression? {
        val possiblyArrayType = originalType.fullyExpandedType(kaptContext.firSession!!)
        var type = possiblyArrayType
        var arrayDimensions = 0
        while (type.isNonPrimitiveArray) {
            type = type.typeArguments[0].type ?: StandardClassIds.Any.constructClassLikeType()
            arrayDimensions++
        }
        val result = convertFirNonArrayType(type, containingClass) ?: return null
        return makeArrayType(result, arrayDimensions)
    }

    private fun convertFirNonArrayType(type: ConeKotlinType, containingClass: ClassNode): Expression? {
        if (type is ConeErrorType) {
            val diagnostic = type.diagnostic as? ConeUnresolvedError
            val simpleName = diagnostic?.qualifier ?: return null
            val outerType = (diagnostic as? ConeUnresolvedNameError)?.receiverInfo?.type
            return if (outerType == null) {
                // An alias of an import is written as the imported name, as `ErrorTypeCorrector` does
                aliasedImport(containingClass, simpleName)?.let { makeQualifiedName(it) } ?: makeSimpleName(simpleName)
            } else {
                val convertedOuterType = convertFirType(outerType, containingClass) ?: return null
                makeSelect(convertedOuterType, simpleName)
            }
        }
        if (type !is ConeLookupTagBasedType) return null
        val classId = (type.lookupTag as? ConeClassLikeLookupTag)?.classId ?: return null
        val fqName = classId.asSingleFqName()
        if (classId.packageFqName == StandardNames.BUILT_INS_PACKAGE_FQ_NAME) {
            val primitiveType = PrimitiveType.getByShortName(classId.relativeClassName.asString())
            if (primitiveType != null) {
                val asmType = Type.getType(JvmPrimitiveType.get(primitiveType).desc)
                return makeType(asmType)
            }
            val primitiveArrayType = PrimitiveType.getByShortArrayName(classId.relativeClassName.asString())
            if (primitiveArrayType != null) {
                val asmType = Type.getType("[" + JvmPrimitiveType.get(primitiveArrayType).desc)
                return makeType(asmType)
            }
        }
        val javaFqName = JavaToKotlinClassMap.mapKotlinToJava(fqName.toUnsafe())?.asSingleFqName() ?: fqName
        return makeQualifiedName(javaFqName)
    }

    private fun convertAnnotationArgumentWithName(
        containingClass: ClassNode,
        constantValue: Any?,
        name: String,
    ): Expression? {
        if (!isValidIdentifier(name)) return null
        val initializer = convertLiteral(containingClass, constantValue)
        return makeAssignExpression(name, initializer)
    }

    private fun checkIfAnnotationValueMatches(asm: Any?, desc: ConstantValue<*>): Boolean {
        return when (asm) {
            null -> desc.value == null
            is Char -> desc is CharValue && desc.value == asm
            is Byte -> desc is ByteValue && desc.value == asm
            is Short -> desc is ShortValue && desc.value == asm
            is Boolean -> desc is BooleanValue && desc.value == asm
            is Int -> desc is IntValue && desc.value == asm
            is Long -> desc is LongValue && desc.value == asm
            is Float -> desc is FloatValue && desc.value == asm
            is Double -> desc is DoubleValue && desc.value == asm
            is String -> desc is StringValue && desc.value == asm
            is ByteArray -> desc is ArrayValue && desc.value.size == asm.size
            is BooleanArray -> desc is ArrayValue && desc.value.size == asm.size
            is CharArray -> desc is ArrayValue && desc.value.size == asm.size
            is ShortArray -> desc is ArrayValue && desc.value.size == asm.size
            is IntArray -> desc is ArrayValue && desc.value.size == asm.size
            is LongArray -> desc is ArrayValue && desc.value.size == asm.size
            is FloatArray -> desc is ArrayValue && desc.value.size == asm.size
            is DoubleArray -> desc is ArrayValue && desc.value.size == asm.size
            is Array<*> -> { // Two-element String array for enumerations ([desc, fieldName])
                assert(asm.size == 2)
                val valueName = (asm[1] as String).takeIf { isValidIdentifier(it) } ?: return false
                // It's not that easy to check types here because of fqName/internalName differences.
                // But enums can't extend other enums, so this should be enough.
                desc is EnumValue && desc.enumEntryName.asString() == valueName
            }

            is List<*> -> {
                desc is ArrayValue
                        && asm.size == desc.value.size
                        && asm.zip(desc.value).all { [eAsm, eDesc] -> checkIfAnnotationValueMatches(eAsm, eDesc) }
            }

            is Type -> desc is KClassValue && typeMapper.mapKClassValue(desc) == asm
            is AnnotationNode -> {
                val annotationValue = (desc as? AnnotationValue)?.value ?: return false
                val arguments = annotationValue.argumentsMapping
                if (typeMapper.mapAnnotationClassId(annotationValue) != Type.getType(asm.desc)) return false
                val asmAnnotationArgs = pairedListToMap(asm.values)
                if (arguments.size != asmAnnotationArgs.size) return false

                for ([descName, descValue] in arguments) {
                    val asmValue = asmAnnotationArgs[descName.asString()] ?: return false
                    if (!checkIfAnnotationValueMatches(asmValue, descValue)) return false
                }

                true
            }

            else -> false
        }
    }

    private fun convertLiteral(containingClass: ClassNode, value: Any?): Expression {
        fun convertArray(elements: List<*>): Expression =
            makeArray(elements.map { convertLiteral(containingClass, it) })

        makeValueOfPrimitiveTypeOrString(value)?.let { return it }

        return when (value) {
            null -> makeNullLiteral()

            is ByteArray -> convertArray(value.asList())
            is BooleanArray -> convertArray(value.asList())
            is CharArray -> convertArray(value.asList())
            is ShortArray -> convertArray(value.asList())
            is IntArray -> convertArray(value.asList())
            is LongArray -> convertArray(value.asList())
            is FloatArray -> convertArray(value.asList())
            is DoubleArray -> convertArray(value.asList())
            is Array<*> -> { // Two-element String array for enumerations ([desc, fieldName])
                assert(value.size == 2)
                val enumType = Type.getType(value[0] as String)
                val valueName = (value[1] as String).takeIf { isValidIdentifier(it) } ?: run {
                    kaptContext.compiler.log.report(kaptContext.kaptError("'${value[1]}' is an invalid Java enum value name"))
                    "InvalidFieldName"
                }

                makeSelect(makeType(enumType), valueName)
            }

            is List<*> -> convertArray(value)

            is Type -> {
                checkIfValidTypeName(containingClass, value)
                makeSelect(makeType(value), "class")
            }

            is AnnotationNode ->
                convertAnnotation(containingClass, value, packageFqName = null)

            else -> throw IllegalArgumentException("Illegal literal expression value: $value (${value::class.java.canonicalName})")
        }
    }

    private fun getDefaultValue(type: Type): Any? = when (type) {
        Type.BYTE_TYPE -> 0
        Type.BOOLEAN_TYPE -> false
        Type.CHAR_TYPE -> '\u0000'
        Type.SHORT_TYPE -> 0
        Type.INT_TYPE -> 0
        Type.LONG_TYPE -> 0L
        Type.FLOAT_TYPE -> 0.0F
        Type.DOUBLE_TYPE -> 0.0
        else -> null
    }

    private fun getFileForClass(c: ClassNode): FirFile? = kaptContext.origins[c]?.declaration?.let(::findFirFile)

    private val aliasedImports = HashMap<FirFile, Map<String, FqName>>()

    private fun aliasedImport(containingClass: ClassNode, name: String): FqName? {
        val file = getFileForClass(containingClass) ?: return null
        val byAlias = aliasedImports.getOrPut(file) {
            file.imports.filter { !it.isAllUnder }
                .mapNotNull { import -> import.aliasName?.let { alias -> import.importedFqName?.let { alias.asString() to it } } }.toMap()
        }
        return byAlias[name]
    }

    private fun reportIfIllegalTypeUsage(containingClass: ClassNode, type: Type) {
        val file = getFileForClass(containingClass)
        importsFromRoot[file]?.let { importsFromRoot ->
            val typeName = type.className
            if (importsFromRoot.contains(typeName)) {
                val msg = "${containingClass.className}: Can't reference type '${typeName}' from default package in Java stub."
                if (strictMode) kaptContext.reportKaptError(msg)
                else kaptContext.logger.warn(msg)
            }
        }
    }

    private fun collectImportsFromRootPackage(): Map<FirFile, Set<String>> =
        kaptContext.compiledClasses.mapNotNull(::getFileForClass).distinct().associateWith { file ->
            file.imports
                .filter { !it.isAllUnder }
                .mapNotNullTo(mutableSetOf()) { im -> im.importedFqName?.takeIf { it.isOneSegmentFQN() }?.asString() }
        }

    //
    // making of stub elements
    //

    protected abstract fun makeNonExistentClassStub(): KaptStub

    protected abstract fun isNonExistentClass(type: Expression): Boolean

    protected abstract fun makeAnnotation(type: Expression, arguments: List<Expression>): Annotation

    internal abstract fun makeQualifiedName(javaName: String): Expression

    internal abstract fun makeQualifiedName(fqName: FqName): Expression

    internal abstract fun makeType(asmType: Type): Expression

    internal abstract fun makeAnnotatedType(type: Expression, annotations: List<Annotation>): Expression

    /**
     * Builds a class type such as `p.@A Outer`, with annotations applied to the class name rather than its package.
     * [internalClassName] must not include an inner-class suffix.
     */
    internal abstract fun makeClassType(
        internalClassName: String,
        annotationsOnClassName: List<Annotation>,
    ): Expression

    internal abstract fun makeSelect(left: Expression, simpleName: String): Expression

    /** Builds an inner class type such as `p.Outer.@A Inner`. */
    internal abstract fun makeInnerClassType(
        outerType: Expression,
        innerClassName: String,
        annotationsOnInnerClassName: List<Annotation>,
    ): Expression

    internal abstract fun makeSimpleName(simpleName: String): Expression

    internal fun makeArrayType(elementType: Expression, arrayDimensions: Int): Expression =
        makeArrayType(elementType, List(arrayDimensions) { emptyList() }, false)

    /**
     * Builds an array type from its non-array [elementType].
     *
     * Each entry in [arrayDimensions] adds one dimension and contains its annotations.
     * Use an empty entry for an unannotated dimension. Entries are ordered from
     * outermost to innermost. The `isVararg` flag may affect the representation of
     * the outermost dimension, e.g. ellipsis vs. brackets in Java.
     */
    internal abstract fun makeArrayType(
        elementType: Expression,
        arrayDimensions: List<List<Annotation>>,
        isVararg: Boolean,
    ): Expression

    internal abstract fun makePrimitiveType(primitiveTypeSig: Char): Expression

    protected abstract fun makeArray(expressions: List<Expression>): Expression

    protected abstract fun makeField(
        field: FieldNode,
        modifiers: Modifiers,
        initializer: Expression?,
        convertedType: Expression
    ): VariableDecl

    protected abstract fun makeEnumValueInitializer(
        name: String,
        args: List<Expression>,
        def: ClassDecl?,
    ): Expression

    protected abstract fun makeClassDecl(
        clazz: ClassNode,
        simpleName: String,
        modifiers: Modifiers,
        genericType: ClassGenericSignature<Expression, TypeParameter>,
        superTypes: ClassSupertypes<Expression>,
        enumValues: List<VariableDecl>,
        members: List<ClassMember<Element>>,
        recordComponents: List<VariableDecl>?,
    ): ClassDecl

    /** Whether [makeClassDecl] can write a record, i.e. the three hooks below are implemented. */
    protected open val supportsRecords: Boolean get() = false

    protected open fun makeRecordComponent(
        field: FieldNode,
        modifiers: Modifiers,
        convertedType: Expression,
    ): VariableDecl = throw UnsupportedOperationException("Records are not supported")

    /** `this.[fieldName] = [parameterName];` */
    protected open fun makeFieldAssignmentStatement(fieldName: String, parameterName: String): Statement =
        throw UnsupportedOperationException("Records are not supported")

    protected open fun makeCast(type: Expression, expression: Expression): Expression =
        throw UnsupportedOperationException("Records are not supported")

    protected abstract fun makeValueOfPrimitiveTypeOrString(value: Any?): Expression?

    protected abstract fun makeNullLiteral(): Expression

    protected abstract fun makeStubForTopLevelClass(
        declaration: IrDeclaration,
        lineMappings: KaptLineMappingCollector,
        packageName: String,
        clazz: ClassNode,
    ): KaptStub?

    internal abstract fun makeTypeApply(type: Expression, typeArguments: List<Expression>): Expression

    protected abstract fun makeAssignExpression(name: String, expression: Expression): Expression

    protected abstract fun makeSingleImport(fqName: FqName): Element
    protected abstract fun makeStarImport(fqName: FqName): Element

    protected abstract fun makeParameter(
        name: String,
        type: Expression,
        modifiers: Modifiers,
    ): VariableDecl

    protected abstract fun makeBlock(statements: List<Statement>): Block
    protected abstract fun makeSimpleCallStatement(name: String, args: List<Expression>): Statement
    protected abstract fun makeThrow(arg: Expression): Statement

    protected abstract fun makeMethod(
        method: MethodNode,
        irClass: IrClass,
        modifiers: Modifiers,
        genericSignature: SignatureParser.MethodGenericSignature<Expression, TypeParameter>,
        parameters: List<VariableDecl>,
        exceptionTypes: List<Expression>,
        body: Block?,
        defaultValue: Expression?,
    ): MethodDecl

    protected abstract fun makeModifiers(kind: ElementKind, isEnumField: Boolean, flags: Long, annotations: List<Annotation>): Modifiers

    internal abstract fun makeTypeParameter(name: String, allBounds: List<Expression>, annotations: List<Annotation>): TypeParameter
    internal abstract fun makeUnboundWildcard(): Expression
    internal abstract fun makeWildcard(asmWilcard: Char, bound: Expression): Expression
}

private class LegacyFunctionTypeKindProjector(private val session: FirSession) : AbstractConeSubstitutor(session.typeContext) {
    fun projectIfNeeded(type: ConeKotlinType): ConeKotlinType? =
        substituteOrNull(type)?.takeUnless { it === type }

    override fun substituteType(type: ConeKotlinType): ConeKotlinType? {
        val classLikeType = type as? ConeClassLikeType ?: return null
        val functionTypeKind = classLikeType.functionTypeKind(session) ?: return null
        if (functionTypeKind.isBuiltin) return null

        val legacySerializationUntil =
            LanguageVersion.fromVersionString(functionTypeKind.serializeAsFunctionWithAnnotationUntil) ?: return null
        if (session.languageVersionSettings.languageVersion >= legacySerializationUntil) return null

        return classLikeType.customFunctionTypeToSimpleFunctionType(session)
    }
}

private fun Any?.isOfPrimitiveType(): Boolean = when (this) {
    is Boolean, is Byte, is Int, is Long, is Short, is Char, is Float, is Double, is UByte, is UShort, is UInt, is ULong -> true
    else -> false
}
