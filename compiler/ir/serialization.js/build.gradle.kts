plugins {
    id("common-configuration")
    id("ide-plugin-dependency-validation-convention")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("test-inputs-check")
}

projectTests {
    testTask()
}

dependencies {

    api(project(":compiler:ir.serialization.common"))

    implementation(project(":compiler:ir.backend.common"))
    implementation(project(":compiler:frontend.common-psi"))
    implementation(project(":compiler:psi:psi-api"))
    implementation(project(":js:js.config"))
    implementation(project(":wasm:wasm.config"))
    implementation(project(":compiler:cli-base"))
    implementation(project(":core:descriptors"))
    implementation(project(":core:compiler.common.wasm"))
    implementation(project(":core:compiler.common.js"))
    implementation(project(":js:js.parser"))
    implementation(project(":kotlin-util-klib-metadata"))
    implementation(project(":core:error.handling"))
    api(project(":compiler:incremental-compilation-klib:api"))

    compileOnly(intellijCore())

    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(testFixtures(project(":compiler:tests-common-new")))
    testImplementation(testFixtures(project(":compiler:ir.serialization.common")))
}

optInToUnsafeDuringIrConstructionAPI()

sourceSets {
    "main" { projectDefault() }
    "test" { projectDefault() }
}
