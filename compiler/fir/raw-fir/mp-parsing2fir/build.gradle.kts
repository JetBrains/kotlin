plugins {
    id("common-configuration")
    id("ide-plugin-dependency-validation-convention")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("java-test-fixtures")
    id("require-explicit-types")
}

group = "org.jetbrains.kotlin.fir"

dependencies {
    api(project(":compiler:fir:raw-fir:raw-fir.common"))
    implementation(project(":compiler:fir:raw-fir:light-tree2fir"))
    implementation(project(":compiler:multiplatform-parsing"))
    implementation(project(":core:language.syntax"))

    // Currently, KMP parse trees are wrapped into the platform `FlyweightCapableTreeStructure`, which leads to using `KtLightSourceElement`.
    // TODO: Remove the dependency in the scope of KT-91322 (when `KmpSourceElement` is introduced)
    implementation(project(":compiler:frontend.common-psi"))

    implementation(libs.org.jetbrains.syntax.api)

    compileOnly(intellijCore())

    testFixturesApi(platform(libs.junit.bom))
    testFixturesApi(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)

    testFixturesApi(testFixtures(project(":compiler:tests-common")))
    testFixturesApi(testFixtures(project(":compiler:tests-common-new")))
    testFixturesApi(testFixtures(project(":compiler:fir:raw-fir:psi2fir")))
    testFixturesApi(testFixtures(project(":compiler:fir:raw-fir:raw-fir.common")))
    testFixturesImplementation(project(":compiler:psi:parser"))
    testImplementation(project(":compiler:psi:parser"))

    testCompileOnly(kotlinTest("junit"))
}

sourceSets {
    "main" { projectDefault() }
    "test" { projectDefault() }
    "testFixtures" { projectDefault() }
}

kotlin {
    compilerOptions.optIn.addAll(
        listOf(
            "org.jetbrains.kotlin.fir.symbols.SymbolInternals",
            "org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess",
            "org.jetbrains.kotlin.types.model.K2Only",
        )
    )
}

projectTests {
    testTask()

    testGenerator("org.jetbrains.kotlin.fir.builder.TestGeneratorForMultiplatformParsing2FirKt", generateTestsInBuildDirectory = true)

    testData(project(":compiler:fir:raw-fir").isolated, "testData")
    testData(project(":compiler").isolated, "testData")
}

