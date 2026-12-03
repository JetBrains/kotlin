/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.target.generator

import com.squareup.kotlinpoet.*
import com.squareup.kotlinpoet.ParameterizedTypeName.Companion.parameterizedBy
import org.jetbrains.kotlin.generators.util.GeneratorsFileUtil
import java.io.Serializable
import java.nio.file.Path
import kotlin.io.path.Path

private const val TARGET_PACKAGE = "org.jetbrains.kotlin.konan.target"
private val KONAN_TARGET = ClassName(TARGET_PACKAGE, "KonanTarget")
private val FAMILY = ClassName(TARGET_PACKAGE, "Family")
private val ARCHITECTURE = ClassName(TARGET_PACKAGE, "Architecture")
private val NAMED = ClassName("org.jetbrains.kotlin.konan.util", "Named")
private val KONAN_TARGET_SET = Set::class.asClassName().parameterizedBy(KONAN_TARGET)

/** A generated file: its path relative to the generation root, and its content. */
class GeneratedFile(val relativePath: Path, val content: String)

/**
 * `KonanTarget.kt` of `:native:kotlin-konan-targets`: the `KonanTarget` objects and the target lists of its companion.
 *
 * The public API is the one the module had when the class was written by hand. The ABI dump of the module checks it.
 */
fun generateKonanTargets(nativeTargets: NativeTargets): GeneratedFile {
    val targetClass = TypeSpec.classBuilder(KONAN_TARGET).apply {
        addModifiers(KModifier.SEALED)
        addAnnotation(AnnotationSpec.builder(Suppress::class).addMember("%S", "ClassName").build())
        addSuperinterface(NAMED)
        addSuperinterface(Serializable::class)
        primaryConstructor(
            FunSpec.constructorBuilder()
                .addParameter("name", String::class)
                .addParameter("family", FAMILY)
                .addParameter("architecture", ARCHITECTURE)
                .build()
        )
        addProperty(PropertySpec.builder("name", String::class, KModifier.OVERRIDE).initializer("name").build())
        addProperty(PropertySpec.builder("family", FAMILY).initializer("family").build())
        addProperty(PropertySpec.builder("architecture", ARCHITECTURE).initializer("architecture").build())

        for (target in nativeTargets.targets) {
            addType(
                TypeSpec.objectBuilder(target.objectName)
                    .superclass(KONAN_TARGET)
                    .addSuperclassConstructorParameter("%S, %T.%L, %T.%L", target.name, FAMILY, target.family, ARCHITECTURE, target.architecture)
                    .build()
            )
        }

        addFunction(
            FunSpec.builder("toString").addModifiers(KModifier.OVERRIDE).returns(String::class).addStatement("return name").build()
        )
        addType(companion(nativeTargets))
        addFunction(
            FunSpec.builder("equals")
                .addModifiers(KModifier.OVERRIDE)
                .addParameter("other", Any::class.asTypeName().copy(nullable = true))
                .returns(Boolean::class)
                .beginControlFlow("return when")
                .addStatement("this === other -> true")
                .addStatement("other !is %T -> false", KONAN_TARGET)
                .addStatement("else -> this.name == other.name && this.family == other.family && this.architecture == other.architecture")
                .endControlFlow()
                .build()
        )
        addFunction(
            FunSpec.builder("hashCode")
                .addModifiers(KModifier.OVERRIDE)
                .returns(Int::class)
                .addStatement("var result = name.hashCode()")
                .addStatement("result = 31 * result + family.hashCode()")
                .addStatement("result = 31 * result + architecture.hashCode()")
                .addStatement("return result")
                .build()
        )
    }.build()

    val file = FileSpec.builder(KONAN_TARGET).withCodeStyle().apply {
        addProperty(
            PropertySpec.builder("DEPRECATION_LINK", String::class, KModifier.PRIVATE, KModifier.CONST)
                .initializer("%S", "https://kotl.in/native-targets-tiers")
                .build()
        )
        addProperty(
            PropertySpec.builder("DEPRECATED_TARGET_MESSAGE", String::class, KModifier.CONST)
                .initializer("%L", stringTemplate("Target will be removed in a future release. See: \$DEPRECATION_LINK"))
                .build()
        )
        addProperty(
            PropertySpec.builder("DEPRECATED_TARGET_AS_ERROR_MESSAGE", String::class, KModifier.CONST)
                .initializer("%L", stringTemplate("Compilation for this target is no longer supported. See: \$DEPRECATION_LINK"))
                .build()
        )
        addType(targetClass)
    }.build()

    return GeneratedFile(Path(file.relativePath), file.render())
}

private fun companion(nativeTargets: NativeTargets): TypeSpec {
    val targets = nativeTargets.targets
    return TypeSpec.companionObjectBuilder().apply {
        addProperty(
            PropertySpec.builder("predefinedTargets", Map::class.asClassName().parameterizedBy(String::class.asClassName(), KONAN_TARGET))
                .addKdoc("All targets, by name.")
                .delegate(lazyBlock("%L.associateBy { it.name }", listOfTargets("listOf", targets, qualified = false)))
                .build()
        )
        addProperty(
            PropertySpec.builder("deprecatedTargets", KONAN_TARGET_SET)
                .addKdoc("The targets that are deprecated with any level.\n\nMade lazy to break a class initialization cycle. See KT-82886")
                .delegate(lazyBlock("%L", listOfTargets("setOf", targets.filter { it.deprecation != null }, qualified = false)))
                .build()
        )
        addProperty(
            PropertySpec.builder("toleratedDeprecatedTargets", KONAN_TARGET_SET)
                .addKdoc("The deprecated targets that are still usable: they are deprecated with a warning.")
                .delegate(lazyBlock("%L", listOfTargets("setOf", targets.filter { it.deprecation == DeprecationLevel.WARNING }, qualified = false)))
                .build()
        )
    }.build()
}

/**
 * `NativeHostsData.kt` of `:native:kotlin-native-utils`: the tables `HostManager` uses to detect the host and to tell
 * which targets it can link.
 */
fun generateNativeHostsData(nativeTargets: NativeTargets): GeneratedFile {
    val hostKey = Pair::class.asClassName().parameterizedBy(String::class.asClassName(), String::class.asClassName())
    val data = TypeSpec.objectBuilder("NativeHostsData").apply {
        addModifiers(KModifier.INTERNAL)
        addKdoc("The hosts that have a Kotlin/Native distribution, from `kotlin-native-targets.yaml`.")
        addFunction(
            FunSpec.builder("hostTargets")
                .addKdoc("The host target of each supported host, by its OS and architecture as `HostManager.hostOs()` and `HostManager.hostArch()` name them.")
                .returns(Map::class.asClassName().parameterizedBy(hostKey, KONAN_TARGET))
                .addCode(
                    "return mapOf(%L)\n",
                    nativeTargets.hosts.joinToCode { CodeBlock.of("%T(%S, %S) to %T.%L", Pair::class, it.os, it.architecture, KONAN_TARGET, it.target.objectName) }
                )
                .build()
        )
        addFunction(
            FunSpec.builder("linkableTargets")
                .addKdoc("The targets each host can link binaries for, by the host target.")
                .returns(Map::class.asClassName().parameterizedBy(KONAN_TARGET, KONAN_TARGET_SET))
                .addCode(
                    "return mapOf(%L)\n",
                    nativeTargets.hosts.joinToCode {
                        CodeBlock.of("%T.%L to %L", KONAN_TARGET, it.target.objectName, listOfTargets("setOf", it.linkableTargets))
                    }
                )
                .build()
        )
    }.build()

    val file = FileSpec.builder(TARGET_PACKAGE, "NativeHostsData").withCodeStyle().addType(data).build()
    return GeneratedFile(Path(file.relativePath), file.render())
}

/**
 * `listOf(...)` or `setOf(...)` of [targets], one per line. Inside `KonanTarget` the objects are in scope, so [qualified] is `false` there.
 */
private fun listOfTargets(function: String, targets: List<NativeTarget>, qualified: Boolean = true): CodeBlock =
    CodeBlock.of(
        "$function(%L)",
        targets.joinToCode { if (qualified) CodeBlock.of("%T.%L", KONAN_TARGET, it.objectName) else CodeBlock.of("%L", it.objectName) }
    )

/**
 * `lazy { ... }` for `by` of a property.
 *
 * KotlinPoet indents the lines of a delegate after the first by two levels, as a continuation. The two unindents put the body one
 * level deeper than the property and the closing brace on the level of the property; the indents restore the balance KotlinPoet expects.
 */
private fun lazyBlock(format: String, vararg args: Any): CodeBlock =
    CodeBlock.builder()
        .add("lazy {\n").unindent()
        .add("$format\n", *args).unindent()
        .add("}").indent().indent()
        .build()

/**
 * A string template, such as `"... ${'$'}CONSTANT"`, as code.
 *
 * Spaces become `·`, KotlinPoet's non-breaking space: KotlinPoet wraps long lines at spaces, which must not happen inside a string.
 */
private fun stringTemplate(template: String): String = "\"" + template.replace(' ', '·') + "\""

/** The code style of the Kotlin/Native sources: four spaces, and no imports of what Kotlin imports by default. */
private fun FileSpec.Builder.withCodeStyle(): FileSpec.Builder = indent("    ").addKotlinDefaultImports()

private fun <T> List<T>.joinToCode(transform: (T) -> CodeBlock): CodeBlock =
    CodeBlock.builder().apply {
        add("\n").indent()
        for (item in this@joinToCode) add("%L,\n", transform(item))
        unindent()
    }.build()

private fun FileSpec.render(): String =
    buildString {
        appendLine(GeneratorsFileUtil.GENERATED_MESSAGE_PREFIX + "native/targets/generator/README.md")
        appendLine(GeneratorsFileUtil.GENERATED_MESSAGE_SUFFIX)
        appendLine()
        writeTo(this)
    }
