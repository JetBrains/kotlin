plugins {
    id("common-configuration")
    id("ide-plugin-dependency-validation-convention")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("gradle-plugin-compiler-dependency-configuration")
    id("generated-sources")
}

dependencies {
    api(project(":core:language.version-settings"))
    api(project(":core:language.targets.jvm"))
    api(project(":compiler:config"))
    api(project(":core:compiler.common.jvm"))
    compileOnly(libs.intellij.asm)
}

sourceSets {
    "main" { projectDefault() }
    "test" { }
}

generatedConfigurationKeys("JVMConfigurationKeys")
