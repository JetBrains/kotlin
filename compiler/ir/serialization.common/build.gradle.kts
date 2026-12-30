plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("gradle-plugin-compiler-dependency-configuration")
    id("java-test-fixtures")
    id("test-inputs-check")
}

projectTests {
    testTask()
}

dependencies {
    api(project(":compiler:ir.tree"))
    api(project(":kotlin-util-klib"))
    implementation(project(":core:descriptors"))
    implementation(project(":core:deserialization.common"))
    implementation(project(":kotlin-util-klib-metadata"))
    implementation(project(":kotlin-tooling-core"))
    api(project(":compiler:util"))
    implementation(project(":compiler:fir:diagnostic-renderers"))
    implementation(project(":compiler:psi:psi-api"))
    implementation(project(":compiler:frontend.common-psi"))
    implementation(project(":compiler:psi:psi-frontend-utils"))
    implementation(project(":compiler:incremental-compilation-klib:api"))
    implementation(project(":core:compiler.common.native"))
    compileOnly(commonDependency("org.jetbrains.kotlin:kotlin-reflect")) { isTransitive = false }
    compileOnly(libs.intellij.fastutil)
    compileOnly(libs.kotlinx.coroutines.core.jvm)

    compileOnly(intellijCore())
    compileOnly(project(":compiler:cli-base"))
    compileOnly(project(":compiler:fir:diagnostic-renderers"))

    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(testFixtures(project(":compiler:tests-common-new")))

    testFixturesApi(libs.junit.jupiter.api)
    testFixturesImplementation(project(":core:descriptors"))
    testFixturesImplementation(testFixtures(project(":compiler:ir.tree")))
}

optInToUnsafeDuringIrConstructionAPI()
optInToObsoleteDescriptorBasedAPI()

sourceSets {
    "main" { projectDefault() }
    "test" { projectDefault() }
    "testFixtures" { projectDefault() }
}
