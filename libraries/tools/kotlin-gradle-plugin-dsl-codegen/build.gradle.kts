import org.jetbrains.kotlin.testFederation.testFederation

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    id("org.jetbrains.kotlin.jvm")
}

dependencies {
    api(gradleApi())
    api(project(":kotlin-gradle-plugin-api"))
    api(project(":native:kotlin-native-utils"))
    implementation(project(":native:kotlin-konan-targets-generator"))
    implementation(testFixtures(project(":generators")))
    implementation(project(":core:util.runtime"))
    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testImplementation(testFixtures(project(":compiler:tests-common")))
    testImplementation(kotlin("test"))
}

val generateGroupName = "Generate"
val nativeTargetsFileProperty = "org.jetbrains.kotlin.generators.gradle.dsl.nativeTargetsFile"

val generateMppTargetContainerWithPresets by generator(
    "org.jetbrains.kotlin.generators.gradle.dsl.MppPresetFunctionsCodegenKt",
    sourceSets["main"]
) {
    group = generateGroupName
    setKGPSourceRootPaths()
    setNativeTargetsFile()
}

val generateAbstractBinaryContainer by generator(
    "org.jetbrains.kotlin.generators.gradle.dsl.MppNativeBinaryDSLCodegenKt",
    sourceSets["main"]
) {
    group = generateGroupName
    setKGPSourceRootPaths()
    setNativeTargetsFile()
}

val generateMppSourceSetConventions by generator(
    "org.jetbrains.kotlin.generators.gradle.dsl.MppSourceSetConventionsCodegenKt",
    sourceSets["main"]
) {
    group = generateGroupName
    setKGPSourceRootPaths()
    setNativeTargetsFile()
}

fun JavaExec.setNativeTargetsFile() {
    inputs.file(kotlinNativeTargetsFile)
        .normalizeLineEndings()
        .withPathSensitivity(PathSensitivity.RELATIVE)
        .withPropertyName("nativeTargetsFile")
    systemProperty(nativeTargetsFileProperty, kotlinNativeTargetsFile.asFile.absolutePath)
}

fun JavaForkOptions.setKGPSourceRootPaths() {
    systemProperty(
        "org.jetbrains.kotlin.generators.gradle.dsl.kotlinGradlePluginSourceRoot",
        project(":kotlin-gradle-plugin").projectDir.resolve("src/common/kotlin").absolutePath
    )

    systemProperty(
        "org.jetbrains.kotlin.generators.gradle.dsl.kotlinGradlePluginApiSourceRoot",
        project(":kotlin-gradle-plugin-api").projectDir.resolve("src/common/kotlin").absolutePath
    )
}

projectTests {
    testTask {
        setKGPSourceRootPaths()
        addFileProperty(kotlinNativeTargetsFile, nativeTargetsFileProperty)

        testFederation {
            smokeTests()
        }
    }
}
