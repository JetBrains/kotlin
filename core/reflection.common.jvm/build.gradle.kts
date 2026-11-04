plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
}

dependencies {
    api(project(":core:compiler.common.jvm"))
}

sourceSets {
    "main" { projectDefault() }
}

jvmToolchains {
    targetBytecodeVersion = JdkMajorVersion.JDK_1_8
}
