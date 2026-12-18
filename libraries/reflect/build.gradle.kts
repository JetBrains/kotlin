import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import com.github.jengelman.gradle.plugins.shadow.transformers.CacheableTransformer
import com.github.jengelman.gradle.plugins.shadow.transformers.ResourceTransformer
import com.github.jengelman.gradle.plugins.shadow.transformers.TransformerContext
import kotlin.metadata.jvm.KotlinModuleMetadata
import kotlin.metadata.jvm.UnstableMetadataApi
import org.apache.tools.zip.ZipEntry
import org.apache.tools.zip.ZipOutputStream
import org.gradle.kotlin.dsl.support.serviceOf
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

description = "Kotlin Full Reflection Library"

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
}

jvmToolchains {
    targetBytecodeVersion = JdkMajorVersion.JDK_1_8
}

sourceSets {
    "main" {
        java.srcDir("$rootDir/core/reflection.jvm/src")
        resources.srcDir("$rootDir/core/reflection.jvm/resources")
    }
    if (kotlinBuildProperties.includeJava9) {
        "java9" {
            java.srcDir("$rootDir/libraries/reflect/api/src/java9/java")
        }
    }
}

optInToK1Deprecation()

publish()

val core = "$rootDir/core"
val relocatedCoreSrc = "${layout.buildDirectory.get().asFile}/core-relocated"

val proguardDeps = configurations.create("proguardDeps")
val proguardAdditionalInJars = configurations.create("proguardAdditionalInJars")

val embedded = configurations.embedded.get()
embedded.isTransitive = false

configurations.compileOnly.get().extendsFrom(embedded)

val bundle = configurations.dependencyScope("bundle")
configurations {
    resolvable("bundleClasses") {
        extendsFrom(bundle)
        attributes {
            attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
            attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.CLASSES))
            attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        }
        isTransitive = false
    }
    resolvable("bundleResources") {
        extendsFrom(bundle)
        attributes {
            attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
            attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.RESOURCES))
            attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        }
        isTransitive = false
    }
}
dependencies {
    api(kotlinStdlib())

    proguardDeps(kotlinStdlib())
    proguardAdditionalInJars(project(":kotlin-annotations-jvm"))

    embedded(project(":core:names")) { isTransitive = false }
    embedded(project(":core:language.model")) { isTransitive = false }
    embedded(project(":core:language.targets")) { isTransitive = false }
    embedded(project(":core:metadata")) { isTransitive = false }
    embedded(project(":core:metadata.jvm")) { isTransitive = false }
    embedded(project(":core:compiler.common")) { isTransitive = false }
    embedded(project(":core:compiler.common.jvm")) { isTransitive = false }
    embedded(project(":core:deserialization.common")) { isTransitive = false }
    embedded(project(":core:deserialization.common.jvm")) { isTransitive = false }
    embedded(project(":core:descriptors")) { isTransitive = false }
    embedded(project(":core:descriptors.jvm")) { isTransitive = false }
    embedded(project(":core:deserialization")) { isTransitive = false }
    embedded(project(":core:descriptors.runtime")) { isTransitive = false }
    embedded(project(":core:reflection.common.jvm")) { isTransitive = false }
    embedded(project(":core:util.runtime")) { isTransitive = false }
    embedded("javax.inject:javax.inject:1") { isTransitive = false }
    embedded(protobufLite()) { isTransitive = false }

    compileOnly("org.jetbrains:annotations:13.0")

    // Declaring kotlin-metadata-jvm dependency as `embedded` is undesirable because it leads to protobuf-generated classes packed twice in
    // the resulting jar. So we declare it as `compileOnly` and pack its output manually in the shadow configuration.
    // Also, we need to compile against the unshaded configuration to avoid having incompatible (located in different packages)
    // protobuf-generated classes because then we would not be able to pass protobuf obtained from descriptors to kotlin-metadata.
    compileOnly(project(":kotlin-metadata-jvm", "unshaded"))
    compileOnly(project(":kotlin-metadata"))
    bundle(project(":kotlin-metadata"))
    bundle(project(":kotlin-metadata-jvm"))
}

if (kotlinBuildProperties.includeJava9) {
    val java9PatchModule = configurations.register("java9PatchModule") {
        extendsFrom(configurations.compileOnly.get())
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib")
        isCanBeResolved = true
    }
    configureJava9Compilation(
        "kotlin.reflect",
        listOf(sourceSets["main"].output, java9PatchModule.get()),
    )
}

tasks.withType<KotlinJvmCompile>().configureEach {
    compilerOptions {
        freeCompilerArgs.set(
            listOf(
                "-opt-in=kotlin.ExperimentalContextParameters",
                "-Xallow-kotlin-package",
                "-Xno-new-java-annotation-targets",
                // TODO: remove once the bootstrap compiler no longer marks -Xrich-errors stdlib binaries as pre-release
                "-Xskip-prerelease-check",
                "-Xdont-warn-on-error-suppression",
            )
        )
        moduleName.set("kotlin-reflection")
    }
}

@CacheableTransformer
@OptIn(UnstableMetadataApi::class)
class KotlinModuleShadowTransformer(private val logger: Logger) : ResourceTransformer {
    @Suppress("ArrayInDataClass")
    private data class Entry(val path: String, val bytes: ByteArray)

    private val data = mutableListOf<Entry>()

    override fun getName() = "KotlinModuleShadowTransformer"

    override fun canTransformResource(element: FileTreeElement): Boolean =
        element.path.substringAfterLast(".") == KOTLIN_MODULE

    override fun transform(context: TransformerContext) {
        fun relocate(content: String): String =
            context.relocators.fold(content) { acc, relocator -> relocator.applyToSourceContent(acc) }

        logger.info("Transforming ${context.path}")
        @Suppress("DEPRECATION") // KT-88445
        val metadata = KotlinModuleMetadata.read(context.inputStream.readBytes())
        val module = metadata.kmModule

        val packageParts = module.packageParts.toMap()
        module.packageParts.clear()
        packageParts.map { (fqName, parts) ->
            require(parts.multiFileClassParts.isEmpty()) { parts.multiFileClassParts } // There are no multi-file class parts in core

            val fileFacades = parts.fileFacades.toList()
            parts.fileFacades.clear()
            fileFacades.mapTo(parts.fileFacades) { relocate(it) }

            relocate(fqName) to parts
        }.toMap(module.packageParts)

        data += Entry(context.path, metadata.write())
    }

    override fun hasTransformedResource(): Boolean = data.isNotEmpty()

    override fun modifyOutputStream(os: ZipOutputStream, preserveFileTimestamps: Boolean) {
        for ((path, bytes) in data) {
            os.putNextEntry(ZipEntry(path))
            os.write(bytes)
        }
        data.clear()
    }

    companion object {
        const val KOTLIN_MODULE = "kotlin_module"
    }
}

val reflectShadowJar = tasks.register<ShadowJar>("reflectShadowJar") {
    archiveClassifier.set("shadow")
    configurations = listOf(embedded)

    from(sourceSets["main"].output)
    if (kotlinBuildProperties.includeJava9) {
        from(sourceSets["java9"].output)
    }
    from(project.configurations.named("bundleClasses")) {
        exclude("META-INF/metadata.kotlin_module")
        exclude("META-INF/metadata.jvm.kotlin_module")
    }
    from(project.configurations.named("bundleResources").get())
    exclude("**/*.proto")
    exclude("org/jetbrains/annotations/Nls*.class")

    if (kotlinBuildProperties.relocation) {
        /*
        Disable Kotlin Module remapping to allow our own 'KotlinModuleMetadataVersionBasedSkippingTransformer' to run
        */
        enableKotlinModuleRemapping = false
        mergeServiceFiles()
        transform(KotlinModuleShadowTransformer(logger))
        relocate("kotlin.metadata", "kotlin.reflect.jvm.internal.impl.km")
        relocate("org.jetbrains.kotlin", "kotlin.reflect.jvm.internal.impl")
        relocate("javax.inject", "kotlin.reflect.jvm.internal.impl.javax.inject")
    }
}

val stripMetadata = tasks.register("stripMetadata") {
    dependsOn(reflectShadowJar)
    val inputJar = provider { reflectShadowJar.get().outputs.files.singleFile }
    val outputJar = fileFrom(base.libsDirectory.asFile.get(), "${base.archivesName.get()}-$version-stripped.jar")

    inputs.file(inputJar).withNormalizer(ClasspathNormalizer::class.java)

    outputs.file(outputJar)
    outputs.cacheIf { true }

    doLast {
        stripMetadata(
            logger = logger,
            classNamePattern = "kotlin/reflect/jvm/internal/impl/.*",
            inFile = inputJar.get(),
            outFile = outputJar,
            preserveFileTimestamps = false
        )
    }
}

val proguard = tasks.register<CacheableProguardTask>("proguard") {
    dependsOn(stripMetadata)

    injars(mapOf("filter" to "!META-INF/versions/**"), stripMetadata.get().outputs.files)
    injars(mapOf("filter" to "!META-INF/**,!**/*.kotlin_builtins"), proguardAdditionalInJars)
    outjars(fileFrom(base.libsDirectory.asFile.get(), "${base.archivesName.get()}-$version-proguard.jar"))

    javaLauncher.set(project.getToolchainLauncherFor(JdkMajorVersion.JDK_1_8))
    libraryjars(mapOf("filter" to "!META-INF/versions/**"), proguardDeps)
    libraryjars(
        project.files(
            javaLauncher.map {
                firstFromJavaHomeThatExists(
                    "jre/lib/rt.jar",
                    "../Classes/classes.jar",
                    jdkHome = it.metadata.installationPath.asFile
                )!!
            }
        )
    )

    configuration("$core/reflection.jvm/reflection.pro")
}

val relocateCoreSources = tasks.register<Copy>("relocateCoreSources") {
    val relocatedCoreSrc = relocatedCoreSrc
    val fs = serviceOf<FileSystemOperations>()
    doFirst {
        fs.delete {
            delete(relocatedCoreSrc)
        }
    }

    from("$core/descriptors/src")
    from("$core/descriptors.common/src")
    from("$core/descriptors.jvm/src")
    from("$core/descriptors.runtime/src")
    from("$core/reflection.common.jvm/src")
    from("$core/deserialization/src")
    from("$core/deserialization/deserialization.common/src")
    from("$core/util.runtime/src")

    exclude("META-INF/services/**")

    into(relocatedCoreSrc)
    includeEmptyDirs = false

    eachFile {
        path = path.replace("org/jetbrains/kotlin", "kotlin/reflect/jvm/internal/impl")
    }

    filter { line ->
        line.replace("org.jetbrains.kotlin", "kotlin.reflect.jvm.internal.impl")
    }
    filter(org.apache.tools.ant.filters.FixCrLfFilter::class, "eol" to org.apache.tools.ant.filters.FixCrLfFilter.CrLf.newInstance("lf"))

    outputs.cacheIf { true }
}

noDefaultJar()

java {
    withSourcesJar()
}

configurePublishedComponent {
    addVariantsFromConfiguration(configurations[JavaPlugin.SOURCES_ELEMENTS_CONFIGURATION_NAME]) { }
}

val sourcesJar = tasks.named<Jar>("sourcesJar") {
    archiveClassifier.set("sources")

    duplicatesStrategy = DuplicatesStrategy.EXCLUDE

    dependsOn(relocateCoreSources)
    from(relocatedCoreSrc)
    from("$core/reflection.jvm/src")
}

tasks.named("assemble").configure { dependsOn(sourcesJar) }
addArtifact("sources", sourcesJar)

val intermediate = when {
    kotlinBuildProperties.proguard -> proguard
    kotlinBuildProperties.relocation -> stripMetadata
    else -> reflectShadowJar
}

val result = tasks.register<Jar>("result") {
    dependsOn(intermediate)
    from {
        zipTree(intermediate.get().singleOutputFile(layout))
    }
    from(zipTree(provider { reflectShadowJar.get().archiveFile.get().asFile })) {
        include("META-INF/versions/**")
        duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    }
    includeEmptyDirs = false
    manifestAttributes(
        manifest,
        component = "Main",
        multiRelease = true
    )
}

javadocJar()

dexMethodCount {
    jarFile.fileProvider(result.map { it.outputs.files.singleFile })
    ownPackages.set(listOf("kotlin.reflect"))
}

tasks.named("assemble").configure { dependsOn(result) }

val shadowConfig = configurations.consumable("shadowJar")
artifacts {
    add("runtimeElements", result.map { it.outputs.files.singleFile })
    add(shadowConfig.name, reflectShadowJar.map { it.outputs.files.singleFile })
}
