plugins {
    id("common-configuration")
    kotlin("jvm")
}

dependencies {
    implementation(kotlinStdlib())
    implementation(project(":compiler:cli"))
    implementation(project(":compiler:cli-jvm"))
    implementation(project(":compiler:ir.backend.common"))
    runtimeOnly(intellijCore())
    runtimeOnly(libs.intellij.fastutil)
    runtimeOnly(libs.intellij.asm)
    runtimeOnly(libs.guava)
    runtimeOnly(libs.opentelemetry.api)
    runtimeOnly(libs.vavr)
    runtimeOnly(protobufFull())
    runtimeOnly(commonDependency("javax.inject"))
    runtimeOnly(commonDependency("org.jetbrains.intellij.deps.jna:jna")) { isTransitive = false }
    runtimeOnly(commonDependency("org.jetbrains.intellij.deps.jna:jna-platform")) { isTransitive = false }
    runtimeOnly(commonDependency("at.yawk.lz4:lz4-java")) { isTransitive = false }
    runtimeOnly(commonDependency("com.fasterxml:aalto-xml")) { isTransitive = false }
    runtimeOnly(commonDependency("org.codehaus.woodstox:stax2-api")) { isTransitive = false }
    runtimeOnly(commonDependency("oro:oro")) { isTransitive = false }
    runtimeOnly(intellijJDom()) { isTransitive = false }
    runtimeOnly(commonDependency("org.jetbrains.intellij.deps:log4j")) { isTransitive = false }
    runtimeOnly(commonDependency("one.util:streamex")) { isTransitive = false }
    runtimeOnly(commonDependency("org.jetbrains.kotlin:kotlin-reflect")) { isTransitive = false }
    runtimeOnly(libs.kotlinx.coroutines.core.jvm)
}

sourceSets {
    "main" { projectDefault() }
    "test" { none() }
}

// Writes the runtime classpath so that the benchmark can be started with a plain `java` command.
tasks.register("writeBenchClasspath") {
    val classpath = sourceSets["main"].runtimeClasspath
    val output = layout.buildDirectory.file("bench-classpath.txt")
    dependsOn(classpath)
    inputs.files(classpath)
    outputs.file(output)
    doLast {
        output.get().asFile.writeText(classpath.files.joinToString(File.pathSeparator))
    }
}
