import GeneratorInputKind.RuntimeClasspath
import org.jetbrains.kotlin.testFederation.Domain.CoreLibs
import org.jetbrains.kotlin.testFederation.testFederation

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("java-test-fixtures")
}

sourceSets {
    "main" { java.srcDirs("main") }
    "testFixtures" { projectDefault() }
    "test" { projectDefault() }
}

fun extraSourceSet(name: String, extendMain: Boolean = true): Triple<SourceSet, Configuration, Configuration> {
    val sourceSet = sourceSets.create(name) {
        java.srcDir(name)
    }
    val api = configurations[sourceSet.apiConfigurationName]
    val implementation = configurations[sourceSet.implementationConfigurationName]
    if (extendMain) {
        dependencies { api(mainSourceSet.output) }
        configurations[sourceSet.runtimeOnlyConfigurationName]
            .extendsFrom(configurations.runtimeClasspath.get())
    }
    return Triple(sourceSet, api, implementation)
}

val (builtinsSourceSet, builtinsApi) = extraSourceSet("builtins", extendMain = false)
val (evaluateSourceSet, evaluateApi, evaluateImplementation) = extraSourceSet("evaluate")
val (protobufSourceSet, protobufApi) = extraSourceSet("protobuf")
val (protobufCompareSourceSet, protobufCompareApi) = extraSourceSet("protobufCompare")
val (wasmSourceSet, wasmApi) = extraSourceSet("wasm")
val (nativeInteropRuntimeSourceSet, nativeInteropRuntimeApi) = extraSourceSet("nativeInteropRuntime")

dependencies {
    api(kotlinStdlib("jdk8"))
    api(project(":core:util.runtime"))
    implementation(project(":compiler:util"))

    api(intellijCore())
    api(libs.intellij.patched.kotlinx.coroutines.core.jvm)
    implementation(intellijJDom())

    // Dependencies of 'intellijCore()' available on Maven Central
    implementation(libs.apache.commons.lang)
    implementation(libs.apache.commons.compress)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.opentelemetry.api) { isTransitive = false }

    testFixturesApi(testFixtures(project(":compiler:tests-common")))
    testFixturesApi(project(":core:util.runtime"))

    builtinsApi("org.jetbrains.kotlin:kotlin-stdlib:$bootstrapKotlinVersion") { isTransitive = false }
    evaluateApi(commonDependency("org.jetbrains.kotlin:kotlin-reflect"))
    evaluateApi(project(":compiler:ir.tree"))
    evaluateImplementation(project(":core:compiler.common.jvm"))
    wasmApi(project(":wasm:wasm.ir"))
    wasmApi(kotlinStdlib())
    protobufApi(kotlinStdlib())
    protobufCompareApi(testFixtures(project(":kotlin-build-common")))
    protobufCompareApi(testFixtures(project(":compiler:tests-common")))
    nativeInteropRuntimeApi(kotlinStdlib())

    testImplementation(builtinsSourceSet.output)
    testImplementation(evaluateSourceSet.output)
    testImplementation(protobufSourceSet.output)
    testImplementation(protobufCompareSourceSet.output)

    testImplementation(project(":compiler:cli"))
    testImplementation(project(":kotlin-build-common"))
    testImplementation(testFixtures(project(":compiler:incremental-compilation-impl")))
    testImplementation(testFixtures(project(":plugins:jvm-abi-gen")))
    testImplementation(testFixtures(project(":plugins:parcelize:parcelize-compiler")))
    testImplementation(testFixtures(project(":kotlin-annotation-processing-cli")))
    testImplementation(testFixtures(project(":kotlin-annotation-processing")))
    testImplementation(testFixtures(project(":kotlin-allopen-compiler-plugin")))
    testImplementation(testFixtures(project(":kotlin-noarg-compiler-plugin")))
    testImplementation(testFixtures(project(":kotlin-lombok-compiler-plugin")))
    testImplementation(testFixtures(project(":kotlin-power-assert-compiler-plugin")))
    testImplementation(testFixtures(project(":kotlin-sam-with-receiver-compiler-plugin")))
    testImplementation(testFixtures(project(":kotlin-assignment-compiler-plugin")))
    testImplementation(testFixtures(project(":kotlinx-serialization-compiler-plugin")))
    testImplementation(testFixtures(project(":kotlin-atomicfu-compiler-plugin")))
    testImplementation(testFixtures(project(":kotlin-dataframe-compiler-plugin")))
    testImplementation(testFixtures(project(":plugins:plugin-sandbox")))
    testImplementation(testFixtures(project(":plugins:plugin-sandbox:plugin-sandbox-ic-test")))
    testImplementation(testFixtures(project(":plugins:plugins-interactions-testing")))
    testImplementation(testFixtures(project(":generators:test-generator")))
    testImplementation(testFixtures(project(":plugins:scripting:scripting-tests")))
    testImplementation(commonDependency("org.jetbrains.kotlin:kotlin-reflect")) { isTransitive = false }
    testImplementation(project(":compiler:arguments"))
    testImplementation(project(":compiler:cli:cli-arguments-generator"))
    testImplementation(testFixtures(project(":compiler:test-infrastructure-utils")))
    testImplementation(testFixtures(project(":compiler:test-infrastructure")))
    testImplementation(testFixtures(project(":compiler:tests-common-new")))
    testImplementation(testFixtures(project(":js:js.tests")))
    testImplementation(project(":kotlin-gradle-compiler-types"))
    testImplementation(project(":compiler:build-tools:kotlin-build-tools-api"))
    testImplementation(project(":jps:jps-common"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
}

projectTests {
    testTask {
        workingDir = rootDir

        testFederation {
            contractTestsFor(CoreLibs)
        }
    }
}

val generateCompilerArgumentsCopy by generator(
    "org.jetbrains.kotlin.generators.arguments.GenerateCompilerArgumentsCopyKt",
    testSourceSet,
    inputKind = RuntimeClasspath
)

val generateProtoBuf by generator(
    "org.jetbrains.kotlin.generators.protobuf.GenerateProtoBufKt",
    protobufSourceSet,
    inputKind = RuntimeClasspath
)

val generateProtoBufCompare by generator(
    "org.jetbrains.kotlin.generators.protobuf.GenerateProtoBufCompare",
    protobufCompareSourceSet,
    inputKind = RuntimeClasspath
)

val generateGradleCompilerTypes by generator(
    "org.jetbrains.kotlin.generators.arguments.GenerateGradleCompilerTypesKt",
    testSourceSet,
    inputKind = RuntimeClasspath
) {
    description = "Generate Kotlin compiler arguments types Gradle representation"
}

val generateGradleOptions by generator(
    "org.jetbrains.kotlin.generators.arguments.GenerateGradleOptionsKt",
    testSourceSet,
    inputKind = RuntimeClasspath
) {
    dependsOn(generateGradleCompilerTypes)
    description = "Generate Gradle plugin compiler options"
}

val generateUnsupportedGradleLanguageVersionsMetadata by generator(
    "org.jetbrains.kotlin.generators.arguments.GenerateUnsupportedGradleLanguageVersionsMetadataKt",
    testSourceSet,
    inputKind = RuntimeClasspath
) {
    description = "Generate Gradle plugin unsupported Kotlin language versions lifecycle metadata"
}

val generateKeywordStrings by generator(
    "org.jetbrains.kotlin.generators.frontend.GenerateKeywordStrings",
    testSourceSet,
    inputKind = RuntimeClasspath
)

val generateDescriptorRendererOptionsCopy by generator(
    "org.jetbrains.kotlin.generators.frontend.GenerateDescriptorRendererOptionsCopy",
    testSourceSet,
    inputKind = RuntimeClasspath
)

val generateBuiltins by generator(
    "org.jetbrains.kotlin.generators.builtins.generateBuiltIns.GenerateBuiltInsKt",
    builtinsSourceSet,
    inputKind = RuntimeClasspath
)

val generateOperationsMap by generator(
    "org.jetbrains.kotlin.generators.evaluate.GenerateOperationsMapKt",
    evaluateSourceSet,
    inputKind = RuntimeClasspath
)

val generateWasmIntrinsics by generator(
    "org.jetbrains.kotlin.generators.wasm.WasmIntrinsicGeneratorKt",
    wasmSourceSet,
    inputKind = RuntimeClasspath
)

val generateNativeInteropRuntime by generator(
    "org.jetbrains.kotlin.generators.native.interopRuntime.NativeInteropRuntimeGeneratorKt",
    nativeInteropRuntimeSourceSet,
    inputKind = RuntimeClasspath,
)
