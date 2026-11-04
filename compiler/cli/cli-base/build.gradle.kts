plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("gradle-plugin-compiler-dependency-configuration")
    id("generated-sources")
    id("test-inputs-check")
}

dependencies {
    api(project(":core:util.runtime"))
    api(project(":compiler:cli-arguments"))
    api(project(":compiler:plugin-api"))
    implementation(project(":compiler:psi:parser"))
    implementation(project(":core:error.handling"))
    implementation(project(":compiler:backend"))
    implementation(project(":compiler:frontend.common"))
    implementation(project(":compiler:frontend.common-psi"))
    implementation(project(":compiler:frontend.common.jvm"))
    implementation(project(":compiler:util"))
    implementation(project(":core:compiler.common.jvm"))

    implementation(project(":compiler:config.jvm"))
    implementation(project(":js:js.config"))
    implementation(project(":wasm:wasm.config"))
    implementation(project(":native:native.config"))

    compileOnly(intellijCore())
    compileOnly(libs.intellij.fastutil)
    compileOnly(libs.intellij.asm)
    compileOnly(commonDependency("org.jetbrains.kotlin:kotlin-reflect")) { isTransitive = false }
    compileOnly(libs.guava)
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter.api)
    testCompileOnly(intellijCore())
    testImplementation(libs.intellij.asm)
    testRuntimeOnly(intellijCore())
    testRuntimeOnly(libs.intellij.fastutil)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
}

sourceSets {
    "main" {
        projectDefault()
    }
    "test" {
        projectDefault()
    }
    "jdk9" {
        java.srcDir("srcJdk9")
    }
}

projectTests {
    testTask()
}

optInToExperimentalCompilerApi()

tasks.jar.configure {
    //excludes unused bunch files
    exclude("META-INF/extensions/*.xml.**")
}

generatedConfigurationKeys("CLIConfigurationKeys")
