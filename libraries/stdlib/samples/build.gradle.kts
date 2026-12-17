plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
}

dependencies {
    api(project(":kotlin-stdlib-jdk8"))
    testImplementation(kotlinTest("junit5"))
}

sourceSets {
    "test" {
        kotlin.srcDir("test")
    }
}

tasks.test.configure {
    useJUnitPlatform()
}

tasks.compileTestKotlin {
    compilerOptions {
        optIn.addAll(
                "kotlin.ExperimentalStdlibApi",
                "kotlin.ExperimentalUnsignedTypes",
                // TODO: remove once `-Xrich-errors` starts implying this OptIn in the bootstrap compiler:
                "kotlin.ExperimentalRichErrorApi",
                "kotlin.time.ExperimentalTime",
        )
        freeCompilerArgs.add("-Xrich-errors")
    }
}
