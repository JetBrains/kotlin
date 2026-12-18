/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.generator

import com.squareup.kotlinpoet.*
import com.squareup.kotlinpoet.ParameterizedTypeName.Companion.parameterizedBy
import org.jetbrains.kotlin.arguments.dsl.base.KotlinCompilerArgumentsLevel
import org.jetbrains.kotlin.arguments.dsl.base.KotlinReleaseVersion
import org.jetbrains.kotlin.arguments.dsl.base.WithKotlinReleaseVersionsMetadata
import org.jetbrains.kotlin.arguments.dsl.types.WithStringRepresentation
import org.jetbrains.kotlin.generators.kotlinpoet.*
import org.jetbrains.kotlin.util.capitalizeDecapitalize.capitalizeAsciiOnly
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.reflect.KClass
import kotlin.reflect.full.allSuperclasses

internal class BtaApiOptionsGenerator(
    override val targetPackage: String,
    private val skipXX: Boolean,
    private val kotlinVersion: KotlinReleaseVersion,
) : BtaOptionsGenerator {
    private val usedEnums = UsedEnums()

    override fun generateArgumentsForLevel(
        level: KotlinCompilerArgumentsLevel,
        parentClass: ClassName?,
        additionalInterfaces: List<ClassName>,
    ): GeneratorOutputs {
        val className = level.name.capitalizeAsciiOnly()
        val mainFileAppendable = createGeneratedFileAppendable()
        val mainFile = FileSpec.builder(targetPackage, className).apply {
            interfaceType(className) {
                addKdoc(levelsSince[level.name] ?: error("Level ${level.name} is missing in levelSince map"))
                if (level.name in experimentalLevelNames) {
                    addAnnotation(ANNOTATION_EXPERIMENTAL)
                }
                parentClass?.let { addSuperinterface(it) }
                additionalInterfaces.forEach { addSuperinterface(it) }
                val argument =
                    generateArgumentType(
                        className,
                        includeSinceVersion = true,
                        registerAsKnownArgument = false,
                        CodeBlock.of(KDOC_BASE_OPTIONS_CLASS, ClassName(targetPackage, className))
                    )
                val argumentTypeName = ClassName(targetPackage, className, argument)
                if (parentClass == null) {
                    addToArgumentStringsFun()
                }
                interfaceType("Builder") {
                    addKdoc("A builder for [$className].")
                    if (level.hadBuildersIntroducedLater) {
                        addKdoc("\n\n@since 2.3.20")
                    }
                    generateGetPutFunctions(argumentTypeName, level)
                    function("build") {
                        addKdoc("Constructs a new immutable [$className] instance with the options set in this builder.")
                        addModifiers(KModifier.ABSTRACT)
                        if (parentClass != null) {
                            addModifiers(KModifier.OVERRIDE)
                        }
                        if (!level.isLeaf()) {
                            addKdoc("\n\n")
                            // builders of non-leaf levels were introduced in 2.4.20, levels added later have them from the start
                            addKdoc(if (level.hadBuildersIntroducedLater) KDOC_SINCE_2_4_20 else levelsSince.getValue(level.name))
                        }
                        returns(ClassName(targetPackage, className))
                    }
                    if (parentClass == null) {
                        addApplyArgumentStringsFun(kotlinVersion)
                        addApplyCommandLineArgumentsFun()
                    } else {
                        addSuperinterface(parentClass.nestedClass("Builder"))
                        additionalInterfaces.forEach { addSuperinterface(it.nestedClass("Builder")) }
                    }
                }
                generateGetPutFunctions(argumentTypeName, level, deprecateSet = true)
                addType(TypeSpec.companionObjectBuilder().apply {
                    generateOptions(level.transformApiArguments(), argumentTypeName, level)
                }.build())
            }
        }.build()
        mainFile.writeTo(mainFileAppendable)
        return GeneratorOutputs(
            ClassName(targetPackage, className),
            listOf(Path(mainFile.relativePath) to mainFileAppendable.toString()),
        )
    }

    override fun generateEnumFiles(): List<Pair<Path, String>> = usedEnums.map { type, level, experimental ->
        val enumConstants = type.java.enumConstants.filterIsInstance<Enum<*>>()
        @Suppress("UNCHECKED_CAST")
        enumConstants as List<WithStringRepresentation>
        val typeSpecBuilder =
            generateEnumTypeBuilder(enumConstants, level, type.toBtaEnumClassName(), kotlinVersion, markDeprecatedEntries = true)
        if (experimental) {
            typeSpecBuilder.addAnnotation(ANNOTATION_EXPERIMENTAL)
        }
        writeEnumFile(typeSpecBuilder.build(), type, targetPackage)
    }

    private fun TypeSpec.Builder.generateOptions(
        arguments: Collection<BtaCompilerArgument<*>>,
        argumentTypeName: ClassName,
        level: KotlinCompilerArgumentsLevel,
    ) {
        arguments.forEach { argument ->
            val name = argument.getOptionId()
            if (skipXX && name.startsWith("XX_")) return@forEach
            val experimental = name.startsWith("XX_") || name.startsWith("X_")

            /**
             * Marks enum to be generated and returns its name
             */
            fun generatedEnumType(type: KClass<*>): ClassName {
                usedEnums.register(type, level, experimental)
                return type.toBtaEnumClassName()
            }

            // argument is newer than current version
            if (argument.introducedSinceVersion > kotlinVersion) {
                return@forEach
            }

            // argument was removed in or before current version - 3
            argument.removedSinceVersion?.let { removedVersion ->
                if (removedVersion <= getOldestSupportedVersion(kotlinVersion)) {
                    return@forEach
                }
            }

            if (argument.wasRemovedBeforeIntroductionOf(level)) {
                return@forEach
            }

            val wasDeprecatedInVersion =
                argument.deprecatedSinceVersion?.takeIf { it <= kotlinVersion }

            // There's no need to generate any classes for custom representations as they're expected to already be there
            val argumentTypeParameter = when (argument.valueType) {
                is BtaCompilerArgumentValueType.SSoTCompilerArgumentValueType -> {
                    val argumentType = argument.valueType.kType
                    val type = argumentType.classifier as? KClass<*> ?: error("Type is not a KClass: $argumentType")
                    when {
                        type.java.isEnum -> {
                            generatedEnumType(type)
                        }
                        type == List::class && (argumentType.arguments.first().type?.classifier as? KClass<*>)?.java?.isEnum == true -> {
                            listTypeNameOf(generatedEnumType(argumentType.arguments.first().type?.classifier as KClass<*>))
                        }
                        else -> {
                            argumentType.asTypeName()
                        }
                    }
                }
                is BtaCompilerArgumentValueType.CustomArgumentValueType -> argument.valueType.type
            }.copy(nullable = argument.valueType.isNullable)

            property(name, argumentTypeName.parameterizedBy(argumentTypeParameter)) {
                annotation<JvmField>()
                // KT-28979 Need a way to escape /* in kdoc comments
                // inserting a zero-width space is not ideal, but we do actually have one compiler argument that breaks the KDoc without it
                addKdoc(argument.description.replace("/*", "/\u200B*").replace("*/", "*\u200B/"))
                maybeAddExperimentalAnnotation(experimental)
                maybeAddDeprecatedAnnotation(argument.removedSinceVersion, wasDeprecatedInVersion, kotlinVersion, kdocPrefix = "\n\n")

                val introducedVersion = argument.introducedSinceVersion
                initializer(
                    "%T(%S, %T(%L, %L, %L))",
                    argumentTypeName,
                    name,
                    kotlinVersionType,
                    introducedVersion.major,
                    introducedVersion.minor,
                    introducedVersion.patch,
                )
            }
        }
    }

    private fun PropertySpec.Builder.maybeAddExperimentalAnnotation(experimental: Boolean) {
        if (experimental) {
            addAnnotation(ANNOTATION_EXPERIMENTAL)
            addKdoc("\n\nWARNING: this option is EXPERIMENTAL and it may be changed in the future without notice or may be removed entirely.")
        }
    }

    fun TypeSpec.Builder.generateGetPutFunctions(parameter: ClassName, level: KotlinCompilerArgumentsLevel, deprecateSet: Boolean = false) {
        function("get") {
            addKdoc(KDOC_OPTIONS_GET)
            addModifiers(KModifier.OPERATOR, KModifier.ABSTRACT)
            val typeParameter = TypeVariableName("V")
            returns(typeParameter)
            addTypeVariable(typeParameter)
            addParameter("key", parameter.parameterizedBy(typeParameter))
        }
        if (!deprecateSet) {
            function("set") {
                addKdoc(KDOC_OPTIONS_SET)
                addModifiers(KModifier.OPERATOR, KModifier.ABSTRACT)
                val typeParameter = TypeVariableName("V")
                addTypeVariable(typeParameter)
                addParameter("key", parameter.parameterizedBy(typeParameter))
                addParameter("value", typeParameter)
            }
        }
        if (level.hadBuildersIntroducedLater) {
            withDeprecationCycle(
                kotlinVersion,
                warnFrom = KotlinReleaseVersion.v2_4_0,
                errorFrom = KotlinReleaseVersion.v2_5_0,
                removeFrom = KotlinReleaseVersion.v2_6_0,
                deprecationMessage = "This method is no longer useful when compiling with Kotlin compiler 2.3.20 and above, as the arguments instance now contains default values for all arguments."
            ) { annotation ->
                function("contains") {
                    annotation?.let { addAnnotation(it) }
                    addKdoc(KDOC_OPTIONS_CONTAINS)
                    addModifiers(KModifier.OPERATOR, KModifier.ABSTRACT)
                    returns(BOOLEAN)
                    addParameter("key", parameter.parameterizedBy(STAR))
                }
            }
        }
    }

    private val KotlinCompilerArgumentsLevel.hadBuildersIntroducedLater: Boolean get() = levelsSince[name] == KDOC_SINCE_2_3_0
}

internal fun TypeSpec.Builder.withDeprecationCycle(
    currentKotlinVersion: KotlinReleaseVersion,
    warnFrom: KotlinReleaseVersion? = null,
    errorFrom: KotlinReleaseVersion? = null,
    hideFrom: KotlinReleaseVersion? = null,
    removeFrom: KotlinReleaseVersion? = null,
    deprecationMessage: String,
    action: TypeSpec.Builder.(AnnotationSpec?) -> Unit,
) {
    val deprecationLevel = when {
        removeFrom != null && currentKotlinVersion >= removeFrom -> return
        hideFrom != null && currentKotlinVersion >= hideFrom -> DeprecationLevel.HIDDEN
        errorFrom != null && currentKotlinVersion >= errorFrom -> DeprecationLevel.ERROR
        warnFrom != null && currentKotlinVersion >= warnFrom -> DeprecationLevel.WARNING
        else -> null
    }
    val annotation = deprecationLevel?.let { deprecationLevel ->
        AnnotationSpec.builder(Deprecated::class.asTypeName()).apply {
            addMember(
                "message = %S",
                deprecationMessage
            )
            addMember("level = %T.%N", DeprecationLevel::class, deprecationLevel.name)
        }.build()
    }
    action(annotation)
}

internal fun TypeSpec.Builder.generateArgumentType(
    argumentsClassName: String,
    includeSinceVersion: Boolean,
    registerAsKnownArgument: Boolean,
    kDoc: CodeBlock? = null,
): String {
    require(argumentsClassName.endsWith("Arguments"))
    val argumentTypeName = argumentsClassName.removeSuffix("s")
    val typeSpec = TypeSpec.classBuilder(argumentTypeName).apply {
        kDoc?.let { addKdoc(it) }
        addTypeVariable(TypeVariableName("V"))
        property<String>("id") {
            initializer("id")
        }
        if (includeSinceVersion) {
            property("availableSinceVersion", kotlinVersionType) {
                initializer("availableSinceVersion")
            }
        }
        primaryConstructor(
            FunSpec.constructorBuilder()
                .addParameter("id", String::class)
                .addParameterIf("availableSinceVersion", kotlinVersionType, includeSinceVersion)
                .build()
        )
        if (registerAsKnownArgument) {
            addInitializerBlock(CodeBlock.of("knownArguments.add(id)"))
        }
    }.build()
    addType(typeSpec)
    return argumentTypeName
}

private fun FunSpec.Builder.addParameterIf(name: String, type: ClassName, condition: Boolean): FunSpec.Builder {
    if (condition) {
        addParameter(name, type)
    }
    return this
}

private fun TypeSpec.Builder.addApplyArgumentStringsFun(kotlinVersion: KotlinReleaseVersion) {
    withDeprecationCycle(
        kotlinVersion,
        warnFrom = KotlinReleaseVersion.v2_5_0,
        errorFrom = KotlinReleaseVersion.v2_6_0,
        removeFrom = KotlinReleaseVersion.v2_7_0,
        deprecationMessage = "This method is deprecated. Use applyCommandLineArguments instead. This will become an error in Kotlin 2.6.0, and will be removed in 2.7.0."
    ) { annotation ->
        function("applyArgumentStrings") {
            addKdoc(
                """
        Deprecated. Use applyCommandLineArguments instead. This will become an error in Kotlin 2.6.0, and will be removed in 2.7.0.
        
        This method is unsafe to use - it wipes all options previously set on this instance to defaults before applying the passed [arguments].
        
        Takes a list of string arguments in the format recognized by the Kotlin CLI compiler and applies the options parsed from them into this instance.
        
        When compiling with Kotlin compiler 2.4.20 and above, parsing errors are collected on this instance and reported as compilation errors when the compilation is executed.
        @throws org.jetbrains.kotlin.buildtools.api.CompilerArgumentsParseException when compiling with Kotlin compiler below 2.4.20 and the `arguments` contain errors and cannot be parsed, or when an unsupported argument has become an error
        """.trimIndent()
            )
            addParameter(
                ParameterSpec.builder("arguments", listTypeNameOf<String>())
                    .addKdoc("a list of arguments for the Kotlin CLI compiler").build()
            )
            annotation?.let {
                addAnnotation(
                    it.toBuilder().addMember("replaceWith = %T(%S)", ReplaceWith::class, "applyCommandLineArguments(arguments)").build()
                )
            }
            this.addModifiers(KModifier.ABSTRACT)
        }
    }
}

private fun TypeSpec.Builder.addApplyCommandLineArgumentsFun() {
    function("applyCommandLineArguments") {
        addKdoc(
            """
        Takes a list of string arguments in the format recognized by the Kotlin CLI compiler and applies the options parsed from them into this instance.
        
        Arguments passed into this function will replace existing values for these arguments that were previously set.
        
        In case of arguments with array type, it's allowed to pass the argument multiple times. In that case, the passed arguments will be
        gathered into a new array, and the new array will replace the previous array contents, if any were set on this object.
        
        In general, using this method should be avoided if possible, and the type-safe [set] method should be used instead. It is provided 
        only to make migration from previous non-BTA integrations to BTA easier. 
        
        Please note that after calling this method, some BTA type-safe synthetic arguments might be lost (though their values will still 
        be accessible through string arguments). 
        Currently, [CommonCompilerArguments.COMPILER_PLUGINS] is one such example where its contents may be translated to related string arguments (-P, -Xplugin and
         -Xcompiler-plugin-order) and the original `COMPILER_PLUGINS` value will be cleared.
        
        When compiling with Kotlin compiler 2.4.20 and above, parsing errors are collected on this instance and reported as compilation errors when the compilation is executed.
        
        Even though this method was introduced in Build Tools API 2.5.0, it's usable when compiling with all supported Kotlin compiler versions.
        
        @throws org.jetbrains.kotlin.buildtools.api.CompilerArgumentsParseException when compiling with Kotlin compiler below 2.4.20 and the `arguments` contain errors and cannot be parsed
        @since 2.5.0
        """.trimIndent()
        )
        addParameter(
            ParameterSpec.builder("arguments", listTypeNameOf<String>())
                .addKdoc("a list of arguments for the Kotlin CLI compiler").build()
        )
        addAnnotation(ANNOTATION_DELICATE_BUILDTOOLS_API)
        this.addModifiers(KModifier.ABSTRACT)
    }
}

private fun TypeSpec.Builder.addToArgumentStringsFun() {
    function("toArgumentStrings") {
        addKdoc("Converts the options to a list of string arguments recognized by the Kotlin CLI compiler.")
        returns(listTypeNameOf<String>())
        this.addModifiers(KModifier.ABSTRACT)
    }
}

/**
 * Marks an argument or an enum entry as deprecated or removed, depending on the state it has in the [kotlinVersion].
 *
 * @param kdocPrefix the text separating the added KDoc from the already existing one
 */
private fun <T> T.maybeAddDeprecatedAnnotation(
    removedVersion: KotlinReleaseVersion?,
    wasDeprecatedInVersion: KotlinReleaseVersion?,
    kotlinVersion: KotlinReleaseVersion,
    kdocPrefix: String,
) where T : Annotatable.Builder<T>, T : Documentable.Builder<T> {
    val paragraphs = mutableListOf<String>()
    if (wasDeprecatedInVersion != null) {
        paragraphs += "Deprecated in Kotlin version ${wasDeprecatedInVersion.releaseName}."
    }
    if (removedVersion != null && removedVersion <= kotlinVersion) {
        addAnnotation(ClassName(API_PACKAGE, "RemovedCompilerArgument"))
        paragraphs += "Removed in Kotlin version ${removedVersion.releaseName}."
    } else if (wasDeprecatedInVersion != null) {
        addAnnotation(ClassName(API_PACKAGE, "DeprecatedCompilerArgument"))
    }
    if (paragraphs.isNotEmpty()) {
        addKdoc("%L%L", kdocPrefix, paragraphs.joinToString("\n\n"))
    }
}

/**
 * @param markDeprecatedEntries whether to mark the entries deprecated or removed in the [kotlinVersion] as such
 */
fun <T> generateEnumTypeBuilder(
    sourceEnum: Collection<T>,
    level: KotlinCompilerArgumentsLevel,
    className: ClassName,
    kotlinVersion: KotlinReleaseVersion,
    markDeprecatedEntries: Boolean = false,
): TypeSpec.Builder where T : Enum<*>, T : WithStringRepresentation {
    return TypeSpec.enumBuilder(className).apply {
        property<String>("stringValue") {
            initializer("stringValue")
        }
        if (btaEnumVersionMap.contains(className)) {
            addKdoc("$KDOC_SINCE ${btaEnumVersionMap.getValue(className).releaseName}")
        } else {
            addKdoc(levelsSince[level.name] ?: error("Level ${level.name} is missing in levelSince map"))
        }
        primaryConstructor(FunSpec.constructorBuilder().addParameter("stringValue", String::class).build())
        val nameAccessor = WithStringRepresentation::stringRepresentation
        sourceEnum.filterNot { it.isRemovedFor(level, kotlinVersion) }.forEach { entry ->
            addEnumConstant(
                entry.name.uppercase(),
                TypeSpec.anonymousClassBuilder().apply {
                    addSuperclassConstructorParameter("%S", nameAccessor.get(entry))
                    val lifecycle = (entry as? WithKotlinReleaseVersionsMetadata)?.releaseVersionsMetadata
                    if (markDeprecatedEntries && lifecycle != null) {
                        maybeAddDeprecatedAnnotation(
                            removedVersion = lifecycle.removedVersion,
                            wasDeprecatedInVersion = lifecycle.deprecatedVersion?.takeIf { it <= kotlinVersion },
                            kotlinVersion = kotlinVersion,
                            kdocPrefix = "",
                        )
                    }
                }.build()
            )
        }
    }
}

fun writeEnumFile(typeSpec: TypeSpec, sourceEnum: KClass<*>, targetPackage: String): Pair<Path, String> {
    val className = sourceEnum.toBtaImplEnumClassName(targetPackage)
    val enumFileAppendable = createGeneratedFileAppendable()
    val enumFile = FileSpec.builder(className).apply {
        addType(typeSpec)
    }.build()
    enumFile.writeTo(enumFileAppendable)
    return Path(enumFile.relativePath) to enumFileAppendable.toString()
}

/**
 * The compiler enums used by the generated arguments of all the levels.
 *
 * An enum may be used by the arguments of several levels, and it's generated once for all of them:
 * - for the level introduced first, so that its `@since` and its entries suit every level using it;
 * - as experimental only if all the arguments using it are experimental.
 */
internal class UsedEnums {
    private class Usage(var level: KotlinCompilerArgumentsLevel, var experimental: Boolean)

    private val usages = linkedMapOf<KClass<*>, Usage>()

    fun register(type: KClass<*>, level: KotlinCompilerArgumentsLevel, experimental: Boolean = false) {
        require(WithStringRepresentation::class in type.allSuperclasses) {
            "Compiler enum ${type.qualifiedName} must implement ${WithStringRepresentation::class.qualifiedName} to be used with BTA."
        }
        val usage = usages[type]
        if (usage == null) {
            usages[type] = Usage(level, experimental)
            return
        }
        usage.experimental = usage.experimental && experimental
        if (level.introducedIn < usage.level.introducedIn) {
            usage.level = level
        }
    }

    fun <R> map(transform: (type: KClass<*>, level: KotlinCompilerArgumentsLevel, experimental: Boolean) -> R): List<R> =
        usages.map { [type, usage] -> transform(type, usage.level, usage.experimental) }

    private val KotlinCompilerArgumentsLevel.introducedIn: KotlinReleaseVersion
        get() = levelsIntroducedIn[name] ?: error("Level $name is missing in levelSince map")
}
